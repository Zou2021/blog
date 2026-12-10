package com.zou.blog.web.controller.admin;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.zou.blog.service.miniapp.MiniappAdminLog;
import com.zou.blog.service.miniapp.MiniappApiException;
import com.zou.blog.service.miniapp.MiniappFeedback;
import com.zou.blog.service.miniapp.MiniappGeneration;
import com.zou.blog.service.miniapp.MiniappIpBan;
import com.zou.blog.service.miniapp.MiniappMembership;
import com.zou.blog.service.miniapp.MiniappNotice;
import com.zou.blog.service.miniapp.MiniappOrder;
import com.zou.blog.service.miniapp.MiniappOrderPage;
import com.zou.blog.service.miniapp.MiniappPage;
import com.zou.blog.service.miniapp.MiniappRecipe;
import com.zou.blog.service.miniapp.MiniappUnavailableException;
import com.zou.blog.service.miniapp.MiniappUser;
import com.zou.blog.service.miniapp.RecipeAdminClient;

import cn.hutool.core.util.StrUtil;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 后台《小程序管理》：炊想小程序的用户、IP 封禁、菜谱、订单、反馈、首页公告、操作日志与概览。
 *
 * <p>数据全部来自 recipe 模块的内部后台 API（{@link RecipeAdminClient}）。小程序服务没起或令牌没配时，
 * 页面显示黄色提示（model 里的 {@code miniappUnavailable}），不会 500；写操作失败走 flash 的 {@code error}。</p>
 */
@Controller
@RequestMapping("/admin/miniapp")
public class MiniappAdminController extends BaseController {

    static final int PAGE_SIZE = 20;
    static final String VIEW_OVERVIEW = "admin/admin_miniapp_overview";
    static final String VIEW_USERS = "admin/admin_miniapp_users";
    static final String VIEW_USER = "admin/admin_miniapp_user";
    static final String VIEW_IP_BANS = "admin/admin_miniapp_ipbans";
    static final String VIEW_RECIPES = "admin/admin_miniapp_recipes";
    static final String VIEW_FEEDBACK = "admin/admin_miniapp_feedback";
    static final String VIEW_ORDERS = "admin/admin_miniapp_orders";
    static final String VIEW_LOGS = "admin/admin_miniapp_logs";
    static final String VIEW_GENERATIONS = "admin/admin_miniapp_generations";
    static final String VIEW_NOTICES = "admin/admin_miniapp_notices";

    private final RecipeAdminClient client;

    @Autowired
    public MiniappAdminController(RecipeAdminClient client) {
        this.client = client;
    }

    // ---------------------------------------------------------------- 概览

    @GetMapping
    public String overview(Model model) {
        try {
            model.addAttribute("overview", client.overview());
            model.addAttribute("recentFeedback", client.feedback(Boolean.FALSE, 1, 5).getList());
            model.addAttribute("recentGenerations", client.generations(null, 1, 10).getList());
        } catch (MiniappUnavailableException e) {
            unavailable(model, e);
        } catch (MiniappApiException e) {
            model.addAttribute("error", e.getMessage());
        }
        // 漏斗单独取：小程序后端还是旧版本（没有 /funnel）时，概览照常显示
        if (model.getAttribute("overview") != null) {
            try {
                model.addAttribute("funnel", client.funnel(7));
            } catch (MiniappUnavailableException | MiniappApiException e) {
                model.addAttribute("funnelError", e.getMessage());
            }
        }
        return VIEW_OVERVIEW;
    }

    // ---------------------------------------------------------------- 用户

    @GetMapping("/users")
    public String users(Model model,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "page", required = false, defaultValue = "1") int page) {
        keyword = clean(keyword);
        status = cleanFlag(status);
        model.addAttribute("keyword", keyword == null ? "" : keyword);
        model.addAttribute("status", status == null ? "" : status);
        MiniappPage<MiniappUser> result = MiniappPage.empty(page, PAGE_SIZE);
        try {
            result = client.users(keyword, toInteger(status), page, PAGE_SIZE);
        } catch (MiniappUnavailableException e) {
            unavailable(model, e);
        } catch (MiniappApiException e) {
            model.addAttribute("error", e.getMessage());
        }
        model.addAttribute("users", result);
        return VIEW_USERS;
    }

    @PostMapping("/users/{id}/status")
    public String updateUserStatus(@PathVariable("id") long id,
            @RequestParam("status") int status,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "filterStatus", required = false) String filterStatus,
            @RequestParam(value = "page", required = false) String page,
            RedirectAttributes redirectAttributes) {
        try {
            MiniappUser user = client.updateUserStatus(id, status == 1, "ADMIN");
            String name = user == null || StrUtil.isBlank(user.getUsername()) ? ("#" + id) : user.getUsername();
            redirectAttributes.addFlashAttribute("message",
                    status == 1 ? "已启用账号 " + name : "已禁用账号 " + name + "，其登录会话已全部失效");
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return redirectToUsers(redirectAttributes, keyword, filterStatus, page);
    }

    @GetMapping("/users/{id}")
    public String userDetail(Model model, @PathVariable("id") long id) {
        model.addAttribute("userId", id);
        try {
            model.addAttribute("membership", client.membership(id));
            model.addAttribute("userOrders", client.orders(id, null, null, 1, 10).getPage().getList());
            model.addAttribute("userGenerations", client.generations(id, 1, 10).getList());
            model.addAttribute("products", products());
        } catch (MiniappUnavailableException e) {
            unavailable(model, e);
        } catch (MiniappApiException e) {
            model.addAttribute("error", e.getMessage());
        }
        return VIEW_USER;
    }

    @PostMapping("/users/{id}/entitlements/{entitlementId}/revoke")
    public String revokeEntitlement(@PathVariable("id") long id,
            @PathVariable("entitlementId") long entitlementId,
            @RequestParam(value = "note", required = false) String note,
            RedirectAttributes redirectAttributes) {
        try {
            MiniappMembership after = client.revoke(entitlementId, clean(note));
            redirectAttributes.addFlashAttribute("message", "已收回权益 #" + entitlementId + remainingText(after));
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/miniapp/users/" + id;
    }

    @PostMapping("/users/{id}/reset-password")
    public String resetPassword(@PathVariable("id") long id,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "filterStatus", required = false) String filterStatus,
            @RequestParam(value = "page", required = false) String page,
            RedirectAttributes redirectAttributes) {
        try {
            String tempPassword = client.resetPassword(id);
            redirectAttributes.addFlashAttribute("message", "已重置用户 #" + id + " 的密码，临时密码只显示这一次，请立即转交用户");
            redirectAttributes.addFlashAttribute("tempPassword", tempPassword);
            redirectAttributes.addFlashAttribute("tempPasswordUserId", id);
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return redirectToUsers(redirectAttributes, keyword, filterStatus, page);
    }

    private String redirectToUsers(RedirectAttributes redirectAttributes, String keyword, String status, String page) {
        addIfPresent(redirectAttributes, "keyword", clean(keyword));
        addIfPresent(redirectAttributes, "status", cleanFlag(status));
        addIfPresent(redirectAttributes, "page", cleanPage(page));
        return "redirect:/admin/miniapp/users";
    }

    // ---------------------------------------------------------------- IP 封禁

    @GetMapping("/ip-bans")
    public String ipBans(Model model,
            @RequestParam(value = "page", required = false, defaultValue = "1") int page) {
        MiniappPage<MiniappIpBan> result = MiniappPage.empty(page, PAGE_SIZE);
        try {
            result = client.ipBans(page, PAGE_SIZE);
        } catch (MiniappUnavailableException e) {
            unavailable(model, e);
        } catch (MiniappApiException e) {
            model.addAttribute("error", e.getMessage());
        }
        model.addAttribute("bans", result);
        return VIEW_IP_BANS;
    }

    @PostMapping("/ip-bans")
    public String banIp(@RequestParam("ip") String ip,
            @RequestParam(value = "reason", required = false) String reason,
            RedirectAttributes redirectAttributes) {
        ip = clean(ip);
        reason = clean(reason);
        if (ip == null) {
            redirectAttributes.addFlashAttribute("error", "请填写要封禁的 IP");
            return "redirect:/admin/miniapp/ip-bans";
        }
        if (!looksLikeIp(ip)) {
            redirectAttributes.addFlashAttribute("error", "IP 格式不对：" + ip);
            return "redirect:/admin/miniapp/ip-bans";
        }
        try {
            MiniappIpBan ban = client.banIp(ip, reason == null ? "后台手动封禁" : reason);
            int affected = ban == null || ban.getAffectedUsers() == null ? 0 : ban.getAffectedUsers();
            redirectAttributes.addFlashAttribute("message", "已封禁 " + ip + "，同时禁用了该 IP 名下 " + affected + " 个账号");
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/miniapp/ip-bans";
    }

    @PostMapping("/ip-bans/{id}/remove")
    public String removeIpBan(@PathVariable("id") long id,
            @RequestParam(value = "reenableUsers", required = false, defaultValue = "false") boolean reenableUsers,
            @RequestParam(value = "page", required = false) String page,
            RedirectAttributes redirectAttributes) {
        try {
            int reenabled = client.removeIpBan(id, reenableUsers);
            redirectAttributes.addFlashAttribute("message",
                    reenableUsers ? "已解封，并恢复了 " + reenabled + " 个因该 IP 被禁用的账号" : "已解封，未恢复相关账号");
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        addIfPresent(redirectAttributes, "page", cleanPage(page));
        return "redirect:/admin/miniapp/ip-bans";
    }

    // ---------------------------------------------------------------- 菜谱

    @GetMapping("/recipes")
    public String recipes(Model model,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "featured", required = false) Boolean featured,
            @RequestParam(value = "page", required = false, defaultValue = "1") int page) {
        keyword = clean(keyword);
        model.addAttribute("keyword", keyword == null ? "" : keyword);
        model.addAttribute("featured", featured);
        MiniappPage<MiniappRecipe> result = MiniappPage.empty(page, PAGE_SIZE);
        try {
            result = client.recipes(keyword, featured, page, PAGE_SIZE);
        } catch (MiniappUnavailableException e) {
            unavailable(model, e);
        } catch (MiniappApiException e) {
            model.addAttribute("error", e.getMessage());
        }
        model.addAttribute("recipes", result);
        return VIEW_RECIPES;
    }

    @PostMapping("/recipes/{id}/featured")
    public String setRecipeFeatured(@PathVariable("id") long id,
            @RequestParam("featured") boolean featured,
            @RequestParam(value = "featuredFilter", required = false) Boolean featuredFilter,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", required = false) String page,
            RedirectAttributes redirectAttributes) {
        try {
            MiniappRecipe recipe = client.setRecipeFeatured(id, featured);
            String title = recipe == null || StrUtil.isBlank(recipe.getTitle()) ? ("#" + id) : recipe.getTitle();
            redirectAttributes.addFlashAttribute("message",
                    featured ? "已把「" + title + "」设为精选" : "已取消「" + title + "」的精选");
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return redirectToRecipes(redirectAttributes, keyword, featuredFilter, page);
    }

    @PostMapping("/recipes/{id}/remove")
    public String removeRecipe(@PathVariable("id") long id,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "featuredFilter", required = false) Boolean featuredFilter,
            @RequestParam(value = "page", required = false) String page,
            RedirectAttributes redirectAttributes) {
        try {
            client.deleteRecipe(id);
            redirectAttributes.addFlashAttribute("message", "菜谱 #" + id + " 已下架，小程序里不再展示");
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return redirectToRecipes(redirectAttributes, keyword, featuredFilter, page);
    }

    private String redirectToRecipes(RedirectAttributes redirectAttributes, String keyword, Boolean featured, String page) {
        addIfPresent(redirectAttributes, "keyword", clean(keyword));
        addIfPresent(redirectAttributes, "featured", featured == null ? null : featured.toString());
        addIfPresent(redirectAttributes, "page", cleanPage(page));
        return "redirect:/admin/miniapp/recipes";
    }

    // ---------------------------------------------------------------- 订单

    @GetMapping("/orders")
    public String orders(Model model,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "env", required = false) String env,
            @RequestParam(value = "userId", required = false) Long userId,
            @RequestParam(value = "page", required = false, defaultValue = "1") int page) {
        status = cleanOrderStatus(status);
        env = cleanFlag(env);
        model.addAttribute("status", status == null ? "" : status);
        model.addAttribute("env", env == null ? "" : env);
        model.addAttribute("userId", userId);
        model.addAttribute("products", products());
        MiniappOrderPage result = new MiniappOrderPage();
        result.setPage(MiniappPage.<MiniappOrder>empty(page, PAGE_SIZE));
        try {
            result = client.orders(userId, status, toInteger(env), page, PAGE_SIZE);
        } catch (MiniappUnavailableException e) {
            unavailable(model, e);
        } catch (MiniappApiException e) {
            model.addAttribute("error", e.getMessage());
        }
        model.addAttribute("orders", result);
        return VIEW_ORDERS;
    }

    @PostMapping("/orders/{outTradeNo}/sync")
    public String syncOrder(@PathVariable("outTradeNo") String outTradeNo,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "env", required = false) String env,
            @RequestParam(value = "userId", required = false) String userId,
            @RequestParam(value = "page", required = false) String page,
            RedirectAttributes redirectAttributes) {
        try {
            MiniappOrder order = client.syncOrder(outTradeNo);
            redirectAttributes.addFlashAttribute("message", order != null && "DELIVERED".equals(order.getStatus())
                    ? "订单 " + outTradeNo + " 已到账" : "订单 " + outTradeNo + " 平台侧还没有支付记录");
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        addIfPresent(redirectAttributes, "status", cleanOrderStatus(status));
        addIfPresent(redirectAttributes, "env", cleanFlag(env));
        addIfPresent(redirectAttributes, "userId", userId != null && userId.matches("\\d{1,18}") ? userId : null);
        addIfPresent(redirectAttributes, "page", cleanPage(page));
        return "redirect:/admin/miniapp/orders";
    }

    @PostMapping("/orders/grant")
    public String grant(@RequestParam("userId") long userId,
            @RequestParam("productId") String productId,
            @RequestParam(value = "note", required = false) String note,
            RedirectAttributes redirectAttributes) {
        try {
            MiniappMembership after = client.grant(userId, productId, clean(note));
            redirectAttributes.addFlashAttribute("message", "已给用户 #" + userId + " 赠送「" + productName(productId) + "」"
                    + remainingText(after));
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
            return "redirect:/admin/miniapp/orders";
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/miniapp/orders";
        }
        return "redirect:/admin/miniapp/users/" + userId;
    }

    // ---------------------------------------------------------------- 操作日志

    @GetMapping("/logs")
    public String logs(Model model,
            @RequestParam(value = "category", required = false) String category,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", required = false, defaultValue = "1") int page) {
        category = cleanLogCategory(category);
        keyword = clean(keyword);
        model.addAttribute("category", category == null ? "" : category);
        model.addAttribute("keyword", keyword == null ? "" : keyword);
        MiniappPage<MiniappAdminLog> result = MiniappPage.empty(page, PAGE_SIZE);
        try {
            result = client.logs(category, keyword, page, PAGE_SIZE);
        } catch (MiniappUnavailableException e) {
            unavailable(model, e);
        } catch (MiniappApiException e) {
            model.addAttribute("error", e.getMessage());
        }
        model.addAttribute("logs", result);
        return VIEW_LOGS;
    }

    // ---------------------------------------------------------------- 调用记录

    @GetMapping("/generations")
    public String generations(Model model,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "userId", required = false) Long userId,
            @RequestParam(value = "page", required = false, defaultValue = "1") int page) {
        status = cleanGenerationStatus(status);
        model.addAttribute("status", status == null ? "" : status);
        model.addAttribute("userId", userId);
        MiniappPage<MiniappGeneration> result = MiniappPage.empty(page, PAGE_SIZE);
        try {
            result = client.generations(userId, status, page, PAGE_SIZE);
        } catch (MiniappUnavailableException e) {
            unavailable(model, e);
        } catch (MiniappApiException e) {
            model.addAttribute("error", e.getMessage());
        }
        model.addAttribute("generations", result);
        return VIEW_GENERATIONS;
    }

    // ---------------------------------------------------------------- 反馈

    @GetMapping("/feedback")
    public String feedback(Model model,
            @RequestParam(value = "feedbackId", required = false) Long feedbackId,
            @RequestParam(value = "handled", required = false) String handled,
            @RequestParam(value = "page", required = false, defaultValue = "1") int page) {
        handled = cleanFlag(handled);
        model.addAttribute("handled", handled == null ? "" : handled);
        MiniappPage<MiniappFeedback> result = MiniappPage.empty(page, PAGE_SIZE);
        try {
            if (feedbackId == null) {
                result = client.feedback(toBoolean(handled), page, PAGE_SIZE);
            } else {
                MiniappFeedback item = client.feedbackById(feedbackId);
                result = new MiniappPage<>(java.util.Collections.singletonList(item), 1, PAGE_SIZE, 1, 1);
                model.addAttribute("focusedFeedback", true);
                model.addAttribute("feedbackThread", client.feedbackThread(feedbackId));
            }
        } catch (MiniappUnavailableException e) {
            unavailable(model, e);
        } catch (MiniappApiException e) {
            model.addAttribute("error", e.getMessage());
        }
        model.addAttribute("feedbackPage", result);
        return VIEW_FEEDBACK;
    }

    @GetMapping("/feedback/{id}/images/{messageId}/{index}")
    public ResponseEntity<byte[]> feedbackImage(@PathVariable long id, @PathVariable long messageId, @PathVariable int index) {
        return feedbackImage(id, messageId, index, false);
    }

    @GetMapping("/feedback/{id}/images/{messageId}/{index}/thumbnail")
    public ResponseEntity<byte[]> feedbackThumbnail(@PathVariable long id, @PathVariable long messageId, @PathVariable int index) {
        return feedbackImage(id, messageId, index, true);
    }

    private ResponseEntity<byte[]> feedbackImage(long id, long messageId, int index, boolean thumbnail) {
        try {
            byte[] image = thumbnail ? client.feedbackImage(id, messageId, index, true) : client.feedbackImage(id, messageId, index);
            return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore())
                    .header("X-Content-Type-Options", "nosniff").body(image);
        } catch (MiniappApiException ex) {
            return ResponseEntity.status("NOT_FOUND".equals(ex.getCode()) ? 404 : 503).build();
        } catch (MiniappUnavailableException ex) {
            return ResponseEntity.status(503).build();
        }
    }

    @PostMapping("/feedback/{id}/handled")
    public String markFeedbackHandled(@PathVariable("id") long id,
            @RequestParam(value = "handled", required = false) String handled,
            @RequestParam(value = "page", required = false) String page,
            @RequestParam(value = "backTo", required = false) String backTo,
            RedirectAttributes redirectAttributes) {
        try {
            client.markFeedbackHandled(id);
            redirectAttributes.addFlashAttribute("message", "反馈 #" + id + " 已标记为处理完成");
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        if ("overview".equals(backTo)) {
            return "redirect:/admin/miniapp";
        }
        addIfPresent(redirectAttributes, "handled", cleanFlag(handled));
        addIfPresent(redirectAttributes, "page", cleanPage(page));
        return "redirect:/admin/miniapp/feedback";
    }

    @PostMapping("/feedback/{id}/reply")
    public String replyFeedback(@PathVariable("id") long id,
            @RequestParam(value = "reply", required = false) String reply,
            @RequestParam(value = "images", required = false) MultipartFile[] images,
            @RequestParam(value = "focused", defaultValue = "false") boolean focused,
            @RequestParam(value = "handled", required = false) String handled,
            @RequestParam(value = "page", required = false) String page,
            RedirectAttributes redirectAttributes) {
        String text = reply == null ? "" : reply.trim();
        if (text.codePointCount(0, text.length()) > 500) {
            redirectAttributes.addFlashAttribute("error", "回复最多 500 字");
        } else {
            try {
                List<String> attachments = encodeReplyImages(images);
                if (text.isEmpty() && attachments.isEmpty()) {
                    redirectAttributes.addFlashAttribute("error", "回复内容不能为空");
                } else {
                    if (attachments.isEmpty()) client.replyFeedback(id, text);
                    else client.replyFeedback(id, text, attachments);
                    redirectAttributes.addFlashAttribute("message", "已回复反馈 #" + id + "，用户在小程序「我的」里会看到红点");
                }
            } catch (MiniappUnavailableException e) {
                flashUnavailable(redirectAttributes, e);
            } catch (MiniappApiException e) {
                redirectAttributes.addFlashAttribute("error", e.getMessage());
            } catch (IOException e) {
                redirectAttributes.addFlashAttribute("error", "图片读取失败，请重新选择");
            } catch (IllegalArgumentException e) {
                redirectAttributes.addFlashAttribute("error", e.getMessage());
            }
        }
        if (focused) {
            redirectAttributes.addAttribute("feedbackId", id);
            return "redirect:/admin/miniapp/feedback";
        }
        addIfPresent(redirectAttributes, "handled", cleanFlag(handled));
        addIfPresent(redirectAttributes, "page", cleanPage(page));
        return "redirect:/admin/miniapp/feedback";
    }

    private static List<String> encodeReplyImages(MultipartFile[] images) throws IOException {
        List<String> encoded = new ArrayList<>();
        if (images == null) return encoded;
        for (MultipartFile file : images) {
            if (file.isEmpty()) continue;
            if (encoded.size() >= 3) throw new IllegalArgumentException("最多添加 3 张图片");
            if (file.getSize() > 1536 * 1024) throw new IllegalArgumentException("单张图片不能超过 1.5 MB");
            encoded.add(Base64.getEncoder().encodeToString(file.getBytes()));
        }
        return encoded;
    }

    // ---------------------------------------------------------------- 首页公告

    /** 公告列表 + 编辑表单；edit=公告 id 时表单回填那一条（只在当前页里找）。 */
    @GetMapping("/notices")
    public String notices(Model model,
            @RequestParam(value = "page", required = false, defaultValue = "1") int page,
            @RequestParam(value = "edit", required = false) Long edit) {
        MiniappPage<MiniappNotice> result = MiniappPage.empty(page, PAGE_SIZE);
        java.util.Map<String, String> links = defaultNoticeLinks();
        try {
            result = client.notices(page, PAGE_SIZE);
            java.util.Map<String, String> fromServer = client.noticeLinks();
            if (fromServer != null && !fromServer.isEmpty()) {
                links = fromServer;
            }
        } catch (MiniappUnavailableException e) {
            unavailable(model, e);
        } catch (MiniappApiException e) {
            model.addAttribute("error", e.getMessage());
        }
        MiniappNotice editing = null;
        if (edit != null && result.getList() != null) {
            for (MiniappNotice n : result.getList()) {
                if (edit.equals(n.getId())) {
                    editing = n;
                }
            }
        }
        model.addAttribute("notices", result);
        model.addAttribute("links", links);
        model.addAttribute("editing", editing);
        return VIEW_NOTICES;
    }

    @PostMapping("/notices")
    public String saveNotice(@RequestParam(value = "id", required = false) Long id,
            @RequestParam("text") String text,
            @RequestParam(value = "link", required = false) String link,
            @RequestParam(value = "level", required = false) String level,
            @RequestParam(value = "startsAt", required = false) String startsAt,
            @RequestParam(value = "endsAt", required = false) String endsAt,
            RedirectAttributes redirectAttributes) {
        text = clean(text);
        if (text == null) {
            redirectAttributes.addFlashAttribute("error", "请填写公告文字");
            return "redirect:/admin/miniapp/notices";
        }
        try {
            long saved = client.saveNotice(id, text, clean(link), clean(level), clean(startsAt), clean(endsAt));
            redirectAttributes.addFlashAttribute("message", (id == null ? "已发布公告 #" : "已保存公告 #") + saved
                    + "，小程序首页最迟 5 分钟内更新");
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            if (id != null) {
                redirectAttributes.addAttribute("edit", id);
            }
        }
        return "redirect:/admin/miniapp/notices";
    }

    @PostMapping("/notices/{id}/online")
    public String setNoticeOnline(@PathVariable("id") long id,
            @RequestParam("online") boolean online,
            @RequestParam(value = "page", required = false) String page,
            RedirectAttributes redirectAttributes) {
        try {
            client.setNoticeOnline(id, online);
            redirectAttributes.addFlashAttribute("message", online ? "公告 #" + id + " 已重新上线" : "公告 #" + id + " 已下线");
        } catch (MiniappUnavailableException e) {
            flashUnavailable(redirectAttributes, e);
        } catch (MiniappApiException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        addIfPresent(redirectAttributes, "page", cleanPage(page));
        return "redirect:/admin/miniapp/notices";
    }

    /** 读不到后端时下拉框用的跳转页面（与 recipe NoticeService.LINKS 一致）。 */
    private static java.util.Map<String, String> defaultNoticeLinks() {
        java.util.Map<String, String> m = new java.util.LinkedHashMap<String, String>();
        m.put("invite", "我邀请的朋友");
        m.put("vip", "会员与次数包");
        m.put("browse", "全部菜谱");
        m.put("fridge", "冰箱里有什么");
        m.put("menu", "一周菜单");
        m.put("party", "请客菜单");
        m.put("about", "关于与说明");
        return m;
    }

    // ---------------------------------------------------------------- 工具

    /** 在售商品（赠送下拉框）；读不到时退回内置清单，页面照样能用。 */
    private java.util.List<java.util.Map<String, Object>> products() {
        try {
            java.util.List<java.util.Map<String, Object>> list = client.products();
            if (list != null && !list.isEmpty()) {
                return list;
            }
        } catch (RuntimeException e) {
            log.warn("小程序管理：读取商品清单失败：{}", e.getMessage());
        }
        java.util.List<java.util.Map<String, Object>> fallback = new java.util.ArrayList<java.util.Map<String, Object>>();
        String[][] items = { { "vip_30d", "炊想月卡" }, { "vip_90d", "炊想季卡" }, { "pack_15", "搭配次数15次" }, { "pack_50", "搭配次数50次" } };
        for (String[] it : items) {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<String, Object>();
            m.put("id", it[0]);
            m.put("name", it[1]);
            fallback.add(m);
        }
        return fallback;
    }

    private String productName(String productId) {
        for (java.util.Map<String, Object> p : products()) {
            if (productId != null && productId.equals(p.get("id"))) {
                return String.valueOf(p.get("name"));
            }
        }
        return productId;
    }

    /** 「，现在可用 N 次」 */
    private static String remainingText(MiniappMembership m) {
        if (m == null || m.getQuota() == null || m.getQuota().getRemaining() == null) {
            return "";
        }
        return "，现在可用 " + m.getQuota().getRemaining() + " 次";
    }

    private static String cleanGenerationStatus(String value) {
        String v = clean(value);
        if (v == null) {
            return null;
        }
        v = v.toUpperCase(java.util.Locale.ROOT);
        return "OK".equals(v) || "FAILED".equals(v) || "REJECTED".equals(v) || "CACHE_HIT".equals(v) || "PENDING".equals(v)
                ? v : null;
    }

    private static String cleanOrderStatus(String value) {
        String v = clean(value);
        return "CREATED".equals(v) || "DELIVERED".equals(v) || "REFUNDED".equals(v) ? v : null;
    }

    private static String cleanLogCategory(String value) {
        String v = clean(value);
        if (v == null) {
            return null;
        }
        v = v.toUpperCase(java.util.Locale.ROOT);
        return "ADMIN".equals(v) || "PAY".equals(v) || "RISK".equals(v) || "OPS".equals(v) ? v : null;
    }

    private void unavailable(Model model, MiniappUnavailableException e) {
        log.warn("小程序管理：{}", e.getMessage());
        model.addAttribute("miniappUnavailable", Boolean.TRUE);
        model.addAttribute("miniappUnavailableReason", e.getMessage());
    }

    private void flashUnavailable(RedirectAttributes redirectAttributes, MiniappUnavailableException e) {
        log.warn("小程序管理：{}", e.getMessage());
        redirectAttributes.addFlashAttribute("error", e.getMessage());
    }

    private static void addIfPresent(RedirectAttributes redirectAttributes, String name, String value) {
        if (value != null && !value.isEmpty()) {
            redirectAttributes.addAttribute(name, value);
        }
    }

    /** 去首尾空白，空串当作没填。 */
    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 筛选用的 0/1 开关，其它值一律当作「全部」。 */
    private static String cleanFlag(String value) {
        String v = clean(value);
        return "0".equals(v) || "1".equals(v) ? v : null;
    }

    private static String cleanPage(String value) {
        String v = clean(value);
        if (v == null || !v.matches("\\d{1,6}") || "1".equals(v)) {
            return null;
        }
        return v;
    }

    private static Integer toInteger(String flag) {
        return flag == null ? null : Integer.valueOf(flag);
    }

    private static Boolean toBoolean(String flag) {
        return flag == null ? null : Boolean.valueOf("1".equals(flag));
    }

    /** 粗略校验 IPv4 / IPv6，细校验交给 recipe。 */
    static boolean looksLikeIp(String ip) {
        if (ip.matches("^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$")) {
            return true;
        }
        return ip.length() <= 45 && ip.matches("^[0-9A-Fa-f:.]+$") && ip.contains(":");
    }
}
