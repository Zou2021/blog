package com.zou.blog.service.miniapp;

import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.servlet.ServletUtil;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 炊想小程序后端（recipe 模块）内部后台 API 的客户端，供《小程序管理》各页使用。
 *
 * <p>每个请求都带 {@code X-Recipe-Admin-Token}；响应统一是 {@code {"success":true,"data":...}} 或
 * {@code {"success":false,"error":{"code":"...","message":"..."}}}。连不上、没配令牌、令牌被拒
 * （recipe 对不满足条件的请求一律回 404 且不带 message）抛 {@link MiniappUnavailableException}，
 * 页面据此显示黄色提示；业务失败抛 {@link MiniappApiException}，由控制器转成 flash 错误。</p>
 */
@Service
public class RecipeAdminClient {

    public static final String TOKEN_HEADER = "X-Recipe-Admin-Token";
    public static final String UNAVAILABLE_MESSAGE = "小程序服务未启动或内部令牌未配置";

    private static final Logger log = LoggerFactory.getLogger(RecipeAdminClient.class);
    private static final int DEFAULT_SIZE = 20;

    private final RestTemplate restTemplate;
    private final MiniappAdminProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Autowired
    public RecipeAdminClient(MiniappAdminProperties properties) {
        this(buildRestTemplate(properties), properties);
    }

    public RecipeAdminClient(RestTemplate restTemplate, MiniappAdminProperties properties) {
        this.restTemplate = restTemplate;
        this.properties = properties;
    }

    private static RestTemplate buildRestTemplate(MiniappAdminProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Math.max(500, properties.getConnectTimeoutMs()));
        factory.setReadTimeout(Math.max(1000, properties.getReadTimeoutMs()));
        return new RestTemplate(factory);
    }

    // ---------------------------------------------------------------- 概览

    public MiniappOverview overview() {
        return objectMapper.convertValue(get("/overview", null), MiniappOverview.class);
    }

    /** 拉新漏斗：{days:[{date, launch, home, recipe, tapGenerate, loginWall, newUsers, …}], total:{…}, channels:[…], scenes:[…]} */
    @SuppressWarnings("unchecked")
    public Map<String, Object> funnel(int days) {
        Map<String, Object> query = new LinkedHashMap<String, Object>();
        query.put("days", days);
        return objectMapper.convertValue(get("/funnel", query), Map.class);
    }

    // ---------------------------------------------------------------- 用户

    public MiniappPage<MiniappUser> users(String keyword, Integer status, int page, int size) {
        Map<String, Object> query = pageQuery(page, size);
        putIfPresent(query, "keyword", keyword);
        putIfPresent(query, "status", status);
        return page(get("/users", query), MiniappUser.class, page, size);
    }

    public MiniappUser updateUserStatus(long userId, boolean enabled, String reason) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("status", enabled ? 1 : 0);
        body.put("reason", reason == null ? "ADMIN" : reason);
        JsonNode data = post("/users/" + userId + "/status", body);
        return objectMapper.convertValue(data.path("user"), MiniappUser.class);
    }

    public String resetPassword(long userId) {
        JsonNode data = post("/users/" + userId + "/reset-password", null);
        return data.path("tempPassword").asText("");
    }

    // ---------------------------------------------------------------- IP 封禁

    public MiniappPage<MiniappIpBan> ipBans(int page, int size) {
        return page(get("/ip-bans", pageQuery(page, size)), MiniappIpBan.class, page, size);
    }

    public MiniappIpBan banIp(String ip, String reason) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("ip", ip);
        body.put("reason", reason);
        JsonNode data = post("/ip-bans", body);
        return objectMapper.convertValue(data.path("ban"), MiniappIpBan.class);
    }

    /** @return 同时恢复的用户数（不勾选恢复时为 0） */
    public int removeIpBan(long banId, boolean reenableUsers) {
        Map<String, Object> query = new LinkedHashMap<String, Object>();
        query.put("reenableUsers", reenableUsers);
        JsonNode data = exchange(HttpMethod.DELETE, "/ip-bans/" + banId, query, null);
        return data.path("reenabledUsers").asInt(0);
    }

    // ---------------------------------------------------------------- 首页公告

    public MiniappPage<MiniappNotice> notices(int page, int size) {
        return page(get("/notices", pageQuery(page, size)), MiniappNotice.class, page, size);
    }

    /** 可选的跳转页面 {key: 名称}（按后端顺序）。 */
    public Map<String, String> noticeLinks() {
        JsonNode data = get("/notices", pageQuery(1, 1));
        return objectMapper.convertValue(data.path("links"),
                new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, String>>() { });
    }

    /** 新建（id 为空）或修改公告，返回公告 id。时间格式 yyyy-MM-ddTHH:mm，空串当没填。 */
    public long saveNotice(Long id, String text, String link, String level, String startsAt, String endsAt) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        if (id != null) {
            body.put("id", String.valueOf(id));
        }
        body.put("text", text);
        body.put("link", link);
        body.put("level", level);
        body.put("startsAt", startsAt);
        body.put("endsAt", endsAt);
        return post("/notices", body).path("id").asLong();
    }

    public void setNoticeOnline(long id, boolean online) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("online", online);
        post("/notices/" + id + "/online", body);
    }

    // ---------------------------------------------------------------- 菜谱

    public MiniappPage<MiniappRecipe> recipes(String keyword, int page, int size) {
        return recipes(keyword, null, page, size);
    }

    public MiniappPage<MiniappRecipe> recipes(String keyword, Boolean featured, int page, int size) {
        Map<String, Object> query = pageQuery(page, size);
        putIfPresent(query, "keyword", keyword);
        putIfPresent(query, "featured", featured);
        return page(get("/recipes", query), MiniappRecipe.class, page, size);
    }

    public MiniappRecipe setRecipeFeatured(long recipeId, boolean featured) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("featured", featured);
        JsonNode data = post("/recipes/" + recipeId + "/featured", body);
        return objectMapper.convertValue(data.path("recipe"), MiniappRecipe.class);
    }

    /** 软删（deleted=1），前台 404、精选不再出现。 */
    public boolean deleteRecipe(long recipeId) {
        JsonNode data = exchange(HttpMethod.DELETE, "/recipes/" + recipeId, null, null);
        return data.path("deleted").asBoolean(true);
    }

    // ---------------------------------------------------------------- 反馈

    public MiniappPage<MiniappFeedback> feedback(Boolean handled, int page, int size) {
        Map<String, Object> query = pageQuery(page, size);
        putIfPresent(query, "handled", handled);
        return page(get("/feedback", query), MiniappFeedback.class, page, size);
    }

    public MiniappFeedback feedbackById(long id) {
        return objectMapper.convertValue(get("/feedback/" + id, null), MiniappFeedback.class);
    }

    public List<MiniappFeedbackMessage> feedbackThread(long id) {
        return feedbackMessages(get("/feedback/" + id + "/thread", null));
    }

    public byte[] feedbackImage(long id, long messageId, int index) {
        return feedbackImage(id, messageId, index, false);
    }

    public byte[] feedbackImage(long id, long messageId, int index, boolean thumbnail) {
        String path = "/feedback/" + id + "/images/" + messageId + "/" + index;
        return java.util.Base64.getDecoder().decode(get(thumbnail ? path + "/thumbnail" : path, null).asText());
    }

    public List<MiniappFeedbackMessage> pendingFeedbackFollowupMail() {
        return feedbackMessages(get("/feedback/followup-mail-pending", null));
    }

    public void acknowledgeFeedbackFollowupMail(long messageId) {
        post("/feedback/followup/" + messageId + "/mail-queued", null);
    }

    private List<MiniappFeedbackMessage> feedbackMessages(JsonNode rows) {
        return objectMapper.convertValue(rows,
                objectMapper.getTypeFactory().constructCollectionType(List.class, MiniappFeedbackMessage.class));
    }

    public List<MiniappFeedback> pendingFeedbackMail() {
        return objectMapper.convertValue(get("/feedback/mail-pending", null),
                objectMapper.getTypeFactory().constructCollectionType(List.class, MiniappFeedback.class));
    }

    public void acknowledgeFeedbackMail(long id) {
        post("/feedback/" + id + "/mail-queued", null);
    }

    public MiniappFeedback markFeedbackHandled(long feedbackId) {
        JsonNode data = post("/feedback/" + feedbackId + "/handled", null);
        return objectMapper.convertValue(data.path("feedback"), MiniappFeedback.class);
    }

    /** 追加一条回复；回复后用户我的页「意见反馈」出现红点。 */
    public MiniappFeedback replyFeedback(long feedbackId, String reply) {
        return replyFeedback(feedbackId, reply, java.util.Collections.emptyList());
    }

    public MiniappFeedback replyFeedback(long feedbackId, String reply, List<String> images) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("reply", reply);
        if (!images.isEmpty()) body.put("images", images);
        JsonNode data = post("/feedback/" + feedbackId + "/reply", body);
        return objectMapper.convertValue(data.path("feedback"), MiniappFeedback.class);
    }

    // ---------------------------------------------------------------- 操作日志

    /** category：ADMIN / PAY / RISK / OPS，空为全部；keyword 模糊匹配对象 / 操作 / 操作人 / 详情。 */
    public MiniappPage<MiniappAdminLog> logs(String category, String keyword, int page, int size) {
        Map<String, Object> query = pageQuery(page, size);
        putIfPresent(query, "category", category);
        putIfPresent(query, "keyword", keyword);
        return page(get("/logs", query), MiniappAdminLog.class, page, size);
    }

    // ---------------------------------------------------------------- 订单与会员

    public MiniappOrderPage orders(Long userId, String status, Integer env, int page, int size) {
        Map<String, Object> query = pageQuery(page, size);
        putIfPresent(query, "userId", userId);
        putIfPresent(query, "status", status);
        putIfPresent(query, "env", env);
        JsonNode data = get("/orders", query);
        MiniappOrderPage result = new MiniappOrderPage();
        result.setPage(page(data, MiniappOrder.class, page, size));
        result.setRevenueFen24h(data.path("revenueFen24h").asLong());
        result.setRevenueFen30d(data.path("revenueFen30d").asLong());
        return result;
    }

    /** 查单：已付款没发货的补发。返回订单最新状态。 */
    public MiniappOrder syncOrder(String outTradeNo) {
        JsonNode data = post("/orders/" + outTradeNo + "/sync", null);
        return objectMapper.convertValue(data, MiniappOrder.class);
    }

    /** 在售商品 [{id, name, kind, priceFen, desc}]（赠送下拉框）。 */
    public java.util.List<Map<String, Object>> products() {
        return objectMapper.convertValue(get("/products", null),
                new com.fasterxml.jackson.core.type.TypeReference<java.util.List<Map<String, Object>>>() { });
    }

    /** 用户详情：基本信息、权益列表、此刻额度。 */
    public MiniappMembership membership(long userId) {
        return objectMapper.convertValue(get("/users/" + userId + "/membership", null), MiniappMembership.class);
    }

    /** 后台赠送会员 / 次数包；返回赠送后的权益与额度（不含 user）。 */
    public MiniappMembership grant(long userId, String productId, String note) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("productId", productId);
        body.put("note", note);
        return objectMapper.convertValue(post("/users/" + userId + "/grant", body), MiniappMembership.class);
    }

    /** 收回一份权益；返回收回后的权益与额度。 */
    public MiniappMembership revoke(long entitlementId, String note) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("note", note);
        return objectMapper.convertValue(post("/entitlements/" + entitlementId + "/revoke", body), MiniappMembership.class);
    }

    // ---------------------------------------------------------------- 调用记录

    public MiniappPage<MiniappGeneration> generations(Long userId, int page, int size) {
        return generations(userId, null, page, size);
    }

    /** 调用记录：status 为 OK / FAILED / REJECTED / CACHE_HIT / PENDING 时过滤。 */
    public MiniappPage<MiniappGeneration> generations(Long userId, String status, int page, int size) {
        Map<String, Object> query = pageQuery(page, size);
        putIfPresent(query, "userId", userId);
        putIfPresent(query, "status", status);
        return page(get("/generations", query), MiniappGeneration.class, page, size);
    }

    // ---------------------------------------------------------------- 底层

    private JsonNode get(String path, Map<String, Object> query) {
        return exchange(HttpMethod.GET, path, query, null);
    }

    private JsonNode post(String path, Object body) {
        return exchange(HttpMethod.POST, path, null, body == null ? new LinkedHashMap<String, Object>() : body);
    }

    static final String ACTOR_HEADER = "X-Recipe-Admin-Actor";
    static final String IP_HEADER = "X-Recipe-Admin-Ip";

    /** 写进小程序「操作日志」的操作人（当前登录的后台管理员）与其 IP；拿不到就不带。 */
    private void addOperator(HttpHeaders headers) {
        Object attrs = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof org.springframework.web.context.request.ServletRequestAttributes)) return;
        javax.servlet.http.HttpServletRequest request =
                ((org.springframework.web.context.request.ServletRequestAttributes) attrs).getRequest();
        javax.servlet.http.HttpSession session = request.getSession(false);
        Object user = session == null ? null : session.getAttribute(com.zou.blog.model.dto.MaydayConst.USER_SESSION_KEY);
        if (user instanceof com.zou.blog.model.domain.User) {
            com.zou.blog.model.domain.User u = (com.zou.blog.model.domain.User) user;
            String name = StrUtil.isNotBlank(u.getUserName()) ? u.getUserName() : u.getUserDisplayName();
            if (StrUtil.isNotBlank(name)) {
                try {
                    headers.set(ACTOR_HEADER, java.net.URLEncoder.encode(name.trim(), "UTF-8"));
                } catch (java.io.UnsupportedEncodingException ignored) {
                    // UTF-8 一定存在
                }
            }
        }
        String ip = ServletUtil.getClientIP(request);
        if (StrUtil.isNotBlank(ip)) headers.set(IP_HEADER, ip);
    }

    private JsonNode exchange(HttpMethod method, String path, Map<String, Object> query, Object body) {
        if (!properties.isConfigured()) {
            throw new MiniappUnavailableException(UNAVAILABLE_MESSAGE + "（RECIPE_ADMIN_TOKEN 为空）");
        }
        URI uri = buildUri(path, query);
        HttpHeaders headers = new HttpHeaders();
        headers.set(TOKEN_HEADER, properties.getToken().trim());
        headers.setAccept(java.util.Collections.singletonList(MediaType.APPLICATION_JSON));
        addOperator(headers);
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        HttpEntity<Object> entity = new HttpEntity<Object>(body, headers);
        String responseBody;
        try {
            ResponseEntity<String> response = restTemplate.exchange(uri, method, entity, String.class);
            responseBody = response.getBody();
        } catch (HttpStatusCodeException e) {
            // 4xx / 5xx：先看包裹里有没有业务错误
            responseBody = e.getResponseBodyAsString();
            JsonNode envelope = parse(responseBody);
            if (envelope == null || !envelope.has("success")) {
                throw new MiniappUnavailableException(UNAVAILABLE_MESSAGE + "（HTTP " + e.getRawStatusCode() + "）", e);
            }
            throw toApiException(envelope, e.getRawStatusCode());
        } catch (ResourceAccessException e) {
            log.warn("小程序后端连接失败 {} {}: {}", method, uri, e.getMessage());
            throw new MiniappUnavailableException(UNAVAILABLE_MESSAGE, e);
        } catch (RestClientException e) {
            throw new MiniappUnavailableException(UNAVAILABLE_MESSAGE + "（" + e.getClass().getSimpleName() + "）", e);
        }
        JsonNode envelope = parse(responseBody);
        if (envelope == null || !envelope.has("success")) {
            throw new MiniappUnavailableException(UNAVAILABLE_MESSAGE + "（响应不是预期格式）");
        }
        if (!envelope.path("success").asBoolean(false)) {
            throw toApiException(envelope, 200);
        }
        JsonNode data = envelope.path("data");
        return data.isMissingNode() ? objectMapper.createObjectNode() : data;
    }

    /** 令牌被拒时 recipe 只回 {"success":false,"error":{"code":"NOT_FOUND"}}，没有 message —— 这是「不可用」而不是业务错误。 */
    private RuntimeException toApiException(JsonNode envelope, int httpStatus) {
        JsonNode error = envelope.path("error");
        String code = error.path("code").asText("UNKNOWN");
        String message = error.path("message").asText("");
        if (message.isEmpty() && ("NOT_FOUND".equals(code) || httpStatus == 404)) {
            return new MiniappUnavailableException(UNAVAILABLE_MESSAGE + "（内部令牌被拒绝）");
        }
        if (message.isEmpty()) {
            message = "小程序服务返回错误：" + code;
        }
        return new MiniappApiException(code, message);
    }

    private URI buildUri(String path, Map<String, Object> query) {
        String base = properties.getBaseUrl() == null ? "" : properties.getBaseUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(base + path);
        if (query != null) {
            for (Map.Entry<String, Object> entry : query.entrySet()) {
                builder.queryParam(entry.getKey(), entry.getValue());
            }
        }
        return builder.build().encode().toUri();
    }

    private JsonNode parse(String body) {
        if (body == null || body.trim().isEmpty()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(body);
            return node != null && node.isObject() ? node : null;
        } catch (IOException e) {
            return null;
        }
    }

    private <T> MiniappPage<T> page(JsonNode data, Class<T> itemType, int requestedPage, int requestedSize) {
        JavaType listType = objectMapper.getTypeFactory().constructCollectionType(List.class, itemType);
        JsonNode items = data.path("items");
        List<T> list = items.isArray()
                ? objectMapper.<List<T>>convertValue(items, listType)
                : new ArrayList<T>();
        int page = data.path("page").asInt(requestedPage);
        int size = data.path("size").asInt(requestedSize);
        long total = data.path("total").asLong(list.size());
        int pages = data.path("pages").asInt(0);
        return new MiniappPage<T>(list, page, size, total, pages);
    }

    private static Map<String, Object> pageQuery(int page, int size) {
        Map<String, Object> query = new LinkedHashMap<String, Object>();
        query.put("page", Math.max(1, page));
        query.put("size", Math.min(100, Math.max(1, size <= 0 ? DEFAULT_SIZE : size)));
        return query;
    }

    private static void putIfPresent(Map<String, Object> query, String name, Object value) {
        if (value == null) {
            return;
        }
        if (value instanceof String && ((String) value).trim().isEmpty()) {
            return;
        }
        query.put(name, value instanceof String ? ((String) value).trim() : value);
    }
}
