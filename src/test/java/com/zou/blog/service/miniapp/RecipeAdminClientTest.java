package com.zou.blog.service.miniapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.ConnectException;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

/**
 * RecipeAdminClient：请求头、分页参数、{success,data,error} 包裹解析，以及三种「不可用」情形。
 */
class RecipeAdminClientTest {

    private static final String BASE = "http://127.0.0.1:8094/recipe/internal/admin";

    private RestTemplate restTemplate = new RestTemplate();
    private MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();

    private RecipeAdminClient client(String token) {
        MiniappAdminProperties properties = new MiniappAdminProperties();
        properties.setBaseUrl(BASE + "/");          // 末尾多一个斜杠也要能拼对
        properties.setToken(token);
        return new RecipeAdminClient(restTemplate, properties);
    }

    @Test
    void feedbackMailboxUsesAuthenticatedInternalRoutes() {
        RecipeAdminClient client = client("local-key");
        String row = "{\"id\":47,\"content\":\"反馈全文\"}";
        server.expect(requestTo(BASE + "/feedback/mail-pending")).andExpect(method(HttpMethod.GET))
                .andExpect(header(RecipeAdminClient.TOKEN_HEADER, "local-key"))
                .andRespond(withSuccess("{\"success\":true,\"data\":[" + row + "]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/feedback/47/mail-queued")).andExpect(method(HttpMethod.POST))
                .andExpect(header(RecipeAdminClient.TOKEN_HEADER, "local-key"))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"queued\":true}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/feedback/47")).andExpect(method(HttpMethod.GET))
                .andExpect(header(RecipeAdminClient.TOKEN_HEADER, "local-key"))
                .andRespond(withSuccess("{\"success\":true,\"data\":" + row + "}", MediaType.APPLICATION_JSON));
        MiniappFeedback pending = client.pendingFeedbackMail().get(0);
        assertThat(pending.getId()).isEqualTo(47L);
        client.acknowledgeFeedbackMail(47L);
        assertThat(client.feedbackById(47L).getContent()).isEqualTo(pending.getContent());
        server.verify();
    }

    @Test
    void overviewSendsTokenHeaderAndUnwrapsData() {
        server.expect(once(), requestTo(BASE + "/overview"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(RecipeAdminClient.TOKEN_HEADER, "secret-token"))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"users\":120,\"usersToday\":3,\"activeUsers24h\":40,"
                        + "\"generations24h\":55,\"billedText24h\":30,\"images24h\":28,\"recipes\":400,\"recipesReady\":380,"
                        + "\"feedbackOpen\":2,\"bannedIps\":1,\"aiStub\":false,\"imageEnabled\":true,\"somethingNew\":1}}",
                        MediaType.APPLICATION_JSON));

        MiniappOverview overview = client("secret-token").overview();

        assertThat(overview.getUsers()).isEqualTo(120);
        assertThat(overview.getFeedbackOpen()).isEqualTo(2);
        assertThat(overview.isImageEnabled()).isTrue();
        assertThat(overview.isAiStub()).isFalse();
        server.verify();
    }

    @Test
    void usersListPassesFiltersAndBuildsAPageCompatibleWithTheAdminPager() {
        server.expect(once(), requestTo(BASE + "/users?page=2&size=20&keyword=xiao%20ming&status=1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(RecipeAdminClient.TOKEN_HEADER, "t"))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"items\":[{\"id\":7,\"username\":\"xiaoming\","
                        + "\"nickname\":\"小明\",\"email\":\"a@b.com\",\"status\":1,\"billed24h\":1,\"favorites\":3,"
                        + "\"createdAt\":\"2026-10-05T08:12:00.000+08:00\"}],\"page\":2,\"size\":20,\"total\":120,\"pages\":6}}",
                        MediaType.APPLICATION_JSON));

        MiniappPage<MiniappUser> page = client("t").users(" xiao ming ", 1, 2, 20);

        assertThat(page.getList()).hasSize(1);
        MiniappUser user = page.getList().get(0);
        assertThat(user.getUsername()).isEqualTo("xiaoming");
        assertThat(user.isEnabled()).isTrue();
        assertThat(user.getCreatedAtText()).isEqualTo("2026-10-05 08:12");
        assertThat(page.getPageNum()).isEqualTo(2);
        assertThat(page.getPages()).isEqualTo(6);
        assertThat(page.getTotal()).isEqualTo(120);
        assertThat(page.isHasPreviousPage()).isTrue();
        assertThat(page.getPrePage()).isEqualTo(1);
        assertThat(page.isHasNextPage()).isTrue();
        assertThat(page.getNextPage()).isEqualTo(3);
        assertThat(page.getNavigatepageNums()).containsExactly(1, 2, 3, 4, 5, 6);
        server.verify();
    }

    @Test
    void blankFiltersAreOmittedAndSizeIsClamped() {
        server.expect(once(), requestTo(BASE + "/recipes?page=1&size=100"))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"items\":[],\"page\":1,\"size\":100,\"total\":0,\"pages\":0}}",
                        MediaType.APPLICATION_JSON));

        MiniappPage<MiniappRecipe> page = client("t").recipes("   ", 0, 500);

        assertThat(page.isEmpty()).isTrue();
        assertThat(page.getPages()).isZero();
        assertThat(page.getNavigatepageNums()).isEmpty();
        server.verify();
    }

    @Test
    void recipeFeaturedFiltersIncludeBothTrueAndFalse() {
        for (boolean featured : new boolean[]{true, false}) {
            server.expect(once(), requestTo(BASE + "/recipes?page=2&size=20&keyword=egg&featured=" + featured))
                    .andExpect(header(RecipeAdminClient.TOKEN_HEADER, "t"))
                    .andRespond(withSuccess("{\"success\":true,\"data\":{\"items\":[],\"page\":2,\"size\":20,\"total\":0,\"pages\":0}}",
                            MediaType.APPLICATION_JSON));
        }
        client("t").recipes(" egg ", Boolean.TRUE, 2, 20);
        client("t").recipes(" egg ", Boolean.FALSE, 2, 20);
        server.verify();
    }

    @Test
    void statusUpdatePostsJsonBodyAndReturnsTheUser() {
        server.expect(once(), requestTo(BASE + "/users/7/status"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(RecipeAdminClient.TOKEN_HEADER, "t"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(0))
                .andExpect(jsonPath("$.reason").value("ADMIN"))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"user\":{\"id\":7,\"username\":\"xiaoming\",\"status\":0,"
                        + "\"disabledReason\":\"ADMIN\"}}}", MediaType.APPLICATION_JSON));

        MiniappUser user = client("t").updateUserStatus(7, false, "ADMIN");

        assertThat(user.getId()).isEqualTo(7);
        assertThat(user.isEnabled()).isFalse();
        assertThat(user.getDisabledReason()).isEqualTo("ADMIN");
        server.verify();
    }

    @Test
    void resetPasswordReturnsTheTemporaryPassword() {
        server.expect(once(), requestTo(BASE + "/users/7/reset-password"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"tempPassword\":\"Ab12Cd34\"}}", MediaType.APPLICATION_JSON));

        assertThat(client("t").resetPassword(7)).isEqualTo("Ab12Cd34");
        server.verify();
    }

    @Test
    void removeIpBanUsesDeleteWithQueryAndReadsReenabledUsers() {
        server.expect(once(), requestTo(BASE + "/ip-bans/3?reenableUsers=true"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header(RecipeAdminClient.TOKEN_HEADER, "t"))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"removed\":true,\"reenabledUsers\":3}}", MediaType.APPLICATION_JSON));

        assertThat(client("t").removeIpBan(3, true)).isEqualTo(3);
        server.verify();
    }

    @Test
    void banIpAndFeaturedAndFeedbackUnwrapTheirNestedObjects() {
        server.expect(once(), requestTo(BASE + "/ip-bans"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.ip").value("1.2.3.4"))
                .andExpect(jsonPath("$.reason").value("刷接口"))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"ban\":{\"id\":9,\"ip\":\"1.2.3.4\",\"source\":\"ADMIN\","
                        + "\"affectedUsers\":2,\"bannedAt\":\"2026-10-05T10:00:00.000+08:00\"}}}", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(BASE + "/recipes/12/featured"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.featured").value(true))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"recipe\":{\"id\":12,\"title\":\"番茄炒蛋\",\"featured\":1,\"deleted\":0}}}",
                        MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(BASE + "/feedback/5/handled"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"feedback\":{\"id\":5,\"handled\":true,\"content\":\"好用\"}}}",
                        MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(BASE + "/recipes/12"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withSuccess("{\"success\":true,\"data\":{\"deleted\":true}}", MediaType.APPLICATION_JSON));

        RecipeAdminClient client = client("t");
        MiniappIpBan ban = client.banIp("1.2.3.4", "刷接口");
        MiniappRecipe recipe = client.setRecipeFeatured(12, true);
        MiniappFeedback feedback = client.markFeedbackHandled(5);
        boolean deleted = client.deleteRecipe(12);

        assertThat(ban.getAffectedUsers()).isEqualTo(2);
        assertThat(ban.getBannedAtText()).isEqualTo("2026-10-05 10:00");
        assertThat(recipe.isFeatured()).isTrue();
        assertThat(recipe.isDeleted()).isFalse();
        assertThat(feedback.isHandled()).isTrue();
        assertThat(deleted).isTrue();
        server.verify();
    }

    @Test
    void businessFailureBecomesApiExceptionWithTheBackendMessage() {
        server.expect(once(), requestTo(BASE + "/recipes/404"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"success\":false,\"error\":{\"code\":\"NOT_FOUND\",\"message\":\"这道菜找不到了\"}}"));

        assertThatThrownBy(() -> client("t").deleteRecipe(404))
                .isInstanceOf(MiniappApiException.class)
                .hasMessage("这道菜找不到了")
                .satisfies(e -> assertThat(((MiniappApiException) e).getCode()).isEqualTo("NOT_FOUND"));
        server.verify();
    }

    @Test
    void successFalseWith200IsAlsoABusinessFailure() {
        server.expect(once(), requestTo(BASE + "/ip-bans"))
                .andRespond(withSuccess("{\"success\":false,\"error\":{\"code\":\"BAD_REQUEST\",\"message\":\"IP 格式不对\"}}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client("t").banIp("abc", null))
                .isInstanceOf(MiniappApiException.class)
                .hasMessage("IP 格式不对");
    }

    @Test
    void connectionFailureBecomesUnavailable() {
        server.expect(once(), requestTo(BASE + "/overview"))
                .andRespond(withException(new ConnectException("Connection refused")));

        assertThatThrownBy(() -> client("t").overview())
                .isInstanceOf(MiniappUnavailableException.class)
                .hasMessageContaining(RecipeAdminClient.UNAVAILABLE_MESSAGE);
    }

    @Test
    void rejectedTokenLooksLikeNotFoundWithoutMessageAndIsReportedAsUnavailable() {
        // recipe 的 InternalAdminInterceptor 对令牌不对/非回环一律 404，且不带 message
        server.expect(once(), requestTo(BASE + "/overview"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"success\":false,\"error\":{\"code\":\"NOT_FOUND\"}}"));

        assertThatThrownBy(() -> client("wrong").overview())
                .isInstanceOf(MiniappUnavailableException.class)
                .hasMessageContaining("令牌");
    }

    @Test
    void nonJsonServerErrorIsUnavailableRatherThanAParseCrash() {
        server.expect(once(), requestTo(BASE + "/overview"))
                .andRespond(withServerError().contentType(MediaType.TEXT_HTML).body("<html>502 Bad Gateway</html>"));

        assertThatThrownBy(() -> client("t").overview())
                .isInstanceOf(MiniappUnavailableException.class)
                .hasMessageContaining("500");
    }

    @Test
    void missingTokenShortCircuitsWithoutAnyRequest() {
        assertThatThrownBy(() -> client("   ").overview())
                .isInstanceOf(MiniappUnavailableException.class)
                .hasMessageContaining("RECIPE_ADMIN_TOKEN");
        server.verify();   // 没有任何期望，也没有任何请求
    }
}
