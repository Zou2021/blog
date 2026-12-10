package com.zou.blog.web.controller.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring5.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JavaxServletWebApplication;

import com.zou.blog.config.thymeleaf.dialect.ThSysDialect;
import com.zou.blog.model.domain.User;
import com.zou.blog.service.miniapp.MiniappAdminLog;
import com.zou.blog.service.miniapp.MiniappApiException;
import com.zou.blog.service.miniapp.MiniappFeedback;
import com.zou.blog.service.miniapp.MiniappFeedbackMessage;
import com.zou.blog.service.miniapp.MiniappGeneration;
import com.zou.blog.service.miniapp.MiniappIpBan;
import com.zou.blog.service.miniapp.MiniappNotice;
import com.zou.blog.service.miniapp.MiniappOrder;
import com.zou.blog.service.miniapp.MiniappOrderPage;
import com.zou.blog.service.miniapp.MiniappOverview;
import com.zou.blog.service.miniapp.MiniappPage;
import com.zou.blog.service.miniapp.MiniappRecipe;
import com.zou.blog.service.miniapp.MiniappUnavailableException;
import com.zou.blog.service.miniapp.MiniappUser;
import com.zou.blog.service.miniapp.RecipeAdminClient;

/**
 * 《小程序管理》控制器：视图名、flash、服务不可用时的提示；最后用真实模板引擎把五个页面渲染一遍。
 */
class MiniappAdminControllerTest {

    private RecipeAdminClient client;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        client = mock(RecipeAdminClient.class);
        // 线上由 CharacterEncodingFilter 把请求设成 UTF-8；standalone 没有过滤器，这里补上，否则中文参数在重定向里会变成 ?
        mvc = MockMvcBuilders.standaloneSetup(new MiniappAdminController(client))
                .defaultRequest(get("/").characterEncoding("UTF-8"))
                .build();
    }

    @Test
    void overviewLoadsNumbersRecentFeedbackAndRecentCalls() throws Exception {
        MiniappOverview overview = new MiniappOverview();
        overview.setUsers(120);
        when(client.overview()).thenReturn(overview);
        when(client.feedback(Boolean.FALSE, 1, 5)).thenReturn(page(Collections.singletonList(feedback(1, false)), 1, 5, 1));
        when(client.generations(null, 1, 10)).thenReturn(page(Collections.singletonList(generation(1)), 1, 10, 1));

        mvc.perform(get("/admin/miniapp"))
                .andExpect(status().isOk())
                .andExpect(view().name(MiniappAdminController.VIEW_OVERVIEW))
                .andExpect(model().attribute("overview", overview))
                .andExpect(model().attributeExists("recentFeedback", "recentGenerations"))
                .andExpect(model().attributeDoesNotExist("miniappUnavailable"));
    }

    @Test
    void unavailableBackendRendersThePageWithAWarningInsteadOf500() throws Exception {
        when(client.overview()).thenThrow(new MiniappUnavailableException(RecipeAdminClient.UNAVAILABLE_MESSAGE + "（测试）"));
        when(client.users(isNull(), isNull(), anyInt(), anyInt()))
                .thenThrow(new MiniappUnavailableException(RecipeAdminClient.UNAVAILABLE_MESSAGE));
        when(client.ipBans(anyInt(), anyInt())).thenThrow(new MiniappUnavailableException(RecipeAdminClient.UNAVAILABLE_MESSAGE));
        when(client.recipes(isNull(), isNull(), anyInt(), anyInt())).thenThrow(new MiniappUnavailableException(RecipeAdminClient.UNAVAILABLE_MESSAGE));
        when(client.feedback(isNull(), anyInt(), anyInt())).thenThrow(new MiniappUnavailableException(RecipeAdminClient.UNAVAILABLE_MESSAGE));

        mvc.perform(get("/admin/miniapp"))
                .andExpect(status().isOk())
                .andExpect(view().name(MiniappAdminController.VIEW_OVERVIEW))
                .andExpect(model().attribute("miniappUnavailable", Boolean.TRUE))
                .andExpect(model().attribute("miniappUnavailableReason", RecipeAdminClient.UNAVAILABLE_MESSAGE + "（测试）"))
                .andExpect(model().attributeDoesNotExist("overview"));
        mvc.perform(get("/admin/miniapp/users"))
                .andExpect(status().isOk())
                .andExpect(view().name(MiniappAdminController.VIEW_USERS))
                .andExpect(model().attribute("miniappUnavailable", Boolean.TRUE))
                .andExpect(model().attributeExists("users"));
        mvc.perform(get("/admin/miniapp/ip-bans"))
                .andExpect(status().isOk())
                .andExpect(view().name(MiniappAdminController.VIEW_IP_BANS))
                .andExpect(model().attribute("miniappUnavailable", Boolean.TRUE));
        mvc.perform(get("/admin/miniapp/recipes"))
                .andExpect(status().isOk())
                .andExpect(view().name(MiniappAdminController.VIEW_RECIPES))
                .andExpect(model().attribute("miniappUnavailable", Boolean.TRUE));
        mvc.perform(get("/admin/miniapp/feedback"))
                .andExpect(status().isOk())
                .andExpect(view().name(MiniappAdminController.VIEW_FEEDBACK))
                .andExpect(model().attribute("miniappUnavailable", Boolean.TRUE));
    }

    @Test
    void userListNormalizesFiltersAndPassesThemToTheClient() throws Exception {
        MiniappPage<MiniappUser> page = page(Collections.singletonList(user(7, true)), 2, 20, 41);
        when(client.users("xiao", 0, 2, MiniappAdminController.PAGE_SIZE)).thenReturn(page);

        mvc.perform(get("/admin/miniapp/users").param("keyword", " xiao ").param("status", "0").param("page", "2"))
                .andExpect(status().isOk())
                .andExpect(view().name(MiniappAdminController.VIEW_USERS))
                .andExpect(model().attribute("users", page))
                .andExpect(model().attribute("keyword", "xiao"))
                .andExpect(model().attribute("status", "0"));

        when(client.users(null, null, 1, MiniappAdminController.PAGE_SIZE)).thenReturn(page);
        mvc.perform(get("/admin/miniapp/users").param("status", "weird"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("keyword", ""))
                .andExpect(model().attribute("status", ""));
    }

    @Test
    void disablingAUserFlashesAMessageAndKeepsTheFilters() throws Exception {
        when(client.updateUserStatus(7, false, "ADMIN")).thenReturn(user(7, false));

        mvc.perform(post("/admin/miniapp/users/7/status").param("status", "0")
                        .param("keyword", "xiao").param("filterStatus", "1").param("page", "3"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/miniapp/users?keyword=xiao&status=1&page=3"))
                .andExpect(flash().attribute("message", "已禁用账号 xiaoming7，其登录会话已全部失效"))
                .andExpect(flash().attributeCount(1));

        when(client.updateUserStatus(7, true, "ADMIN")).thenReturn(user(7, true));
        mvc.perform(post("/admin/miniapp/users/7/status").param("status", "1").param("page", "1"))
                .andExpect(redirectedUrl("/admin/miniapp/users"))
                .andExpect(flash().attribute("message", "已启用账号 xiaoming7"));
    }

    @Test
    void resetPasswordFlashesTheTemporaryPasswordOnce() throws Exception {
        when(client.resetPassword(7)).thenReturn("Ab12Cd34");

        mvc.perform(post("/admin/miniapp/users/7/reset-password"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/miniapp/users"))
                .andExpect(flash().attribute("tempPassword", "Ab12Cd34"))
                .andExpect(flash().attribute("tempPasswordUserId", 7L))
                .andExpect(flash().attributeExists("message"));
    }

    @Test
    void writeFailuresBecomeFlashErrorsNot500() throws Exception {
        when(client.resetPassword(8)).thenThrow(new MiniappUnavailableException(RecipeAdminClient.UNAVAILABLE_MESSAGE));
        mvc.perform(post("/admin/miniapp/users/8/reset-password"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/miniapp/users"))
                .andExpect(flash().attribute("error", RecipeAdminClient.UNAVAILABLE_MESSAGE))
                .andExpect(flash().attributeCount(1));

        when(client.deleteRecipe(404)).thenThrow(new MiniappApiException("NOT_FOUND", "这道菜找不到了"));
        mvc.perform(post("/admin/miniapp/recipes/404/remove").param("keyword", "鱼"))
                .andExpect(redirectedUrl("/admin/miniapp/recipes?keyword=%E9%B1%BC"))
                .andExpect(flash().attribute("error", "这道菜找不到了"));
    }

    @Test
    void ipBanFormValidatesBeforeCallingTheBackend() throws Exception {
        mvc.perform(post("/admin/miniapp/ip-bans").param("ip", "   "))
                .andExpect(redirectedUrl("/admin/miniapp/ip-bans"))
                .andExpect(flash().attribute("error", "请填写要封禁的 IP"));
        mvc.perform(post("/admin/miniapp/ip-bans").param("ip", "not-an-ip"))
                .andExpect(redirectedUrl("/admin/miniapp/ip-bans"))
                .andExpect(flash().attribute("error", "IP 格式不对：not-an-ip"));
        verify(client, never()).banIp(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());

        MiniappIpBan ban = new MiniappIpBan();
        ban.setIp("1.2.3.4");
        ban.setAffectedUsers(2);
        when(client.banIp("1.2.3.4", "刷接口")).thenReturn(ban);
        mvc.perform(post("/admin/miniapp/ip-bans").param("ip", " 1.2.3.4 ").param("reason", "刷接口"))
                .andExpect(redirectedUrl("/admin/miniapp/ip-bans"))
                .andExpect(flash().attribute("message", "已封禁 1.2.3.4，同时禁用了该 IP 名下 2 个账号"));

        when(client.banIp("2001:db8::1", "后台手动封禁")).thenReturn(ban);
        mvc.perform(post("/admin/miniapp/ip-bans").param("ip", "2001:db8::1"))
                .andExpect(flash().attributeExists("message"));
    }

    @Test
    void unbanPassesTheReenableChoiceThrough() throws Exception {
        when(client.removeIpBan(3, true)).thenReturn(2);
        mvc.perform(post("/admin/miniapp/ip-bans/3/remove").param("reenableUsers", "true").param("page", "2"))
                .andExpect(redirectedUrl("/admin/miniapp/ip-bans?page=2"))
                .andExpect(flash().attribute("message", "已解封，并恢复了 2 个因该 IP 被禁用的账号"));

        when(client.removeIpBan(4, false)).thenReturn(0);
        mvc.perform(post("/admin/miniapp/ip-bans/4/remove"))
                .andExpect(redirectedUrl("/admin/miniapp/ip-bans"))
                .andExpect(flash().attribute("message", "已解封，未恢复相关账号"));
        verify(client).removeIpBan(eq(4L), anyBoolean());
    }

    @Test
    void recipeFeaturedAndRemoveRedirectBackToTheFilteredList() throws Exception {
        when(client.setRecipeFeatured(12, true)).thenReturn(recipe(12, true, false));
        mvc.perform(post("/admin/miniapp/recipes/12/featured").param("featured", "true").param("keyword", "番茄").param("page", "2"))
                .andExpect(redirectedUrl("/admin/miniapp/recipes?keyword=%E7%95%AA%E8%8C%84&page=2"))
                .andExpect(flash().attribute("message", "已把「番茄炒蛋 12」设为精选"));

        when(client.deleteRecipe(12)).thenReturn(true);
        mvc.perform(post("/admin/miniapp/recipes/12/remove"))
                .andExpect(redirectedUrl("/admin/miniapp/recipes"))
                .andExpect(flash().attribute("message", "菜谱 #12 已下架，小程序里不再展示"));
    }

    @Test
    void featuredFilterRendersSelectedValueAndSurvivesPaginationAndActions() {
        Map<String, Object> model = new HashMap<>();
        model.put("recipes", page(Arrays.asList(recipe(4, false, false)), 2, 20, 60));
        model.put("keyword", "鸡蛋 & 豆腐");
        model.put("featured", false);
        Document html = Jsoup.parse(render("admin/admin_miniapp_recipes", model));
        assertThat(html.selectFirst("#recipeFeatured option[selected]").val()).isEqualTo("false");
        assertThat(html.select(".pagination a")).isNotEmpty().allSatisfy(link -> {
            assertThat(link.attr("href")).contains("featured=false", "keyword=%E9%B8%A1%E8%9B%8B%20%26%20%E8%B1%86%E8%85%90");
        });
        assertThat(html.select("form[method=post] input[name=featuredFilter]")).hasSize(2)
                .allSatisfy(input -> assertThat(input.val()).isEqualTo("false"));
        assertThat(html.selectFirst("form[action$='/featured'] input[name=featured]").val()).isEqualTo("true");
    }

    @Test
    void recipesFilterAndMutationsRetainExplicitNonFeaturedSelection() throws Exception {
        when(client.recipes("番茄", Boolean.FALSE, 2, MiniappAdminController.PAGE_SIZE))
                .thenReturn(page(Collections.singletonList(recipe(12, false, false)), 2, 20, 21));
        mvc.perform(get("/admin/miniapp/recipes").param("keyword", " 番茄 ").param("featured", "false").param("page", "2"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("featured", Boolean.FALSE))
                .andExpect(model().attribute("keyword", "番茄"));
        verify(client).recipes("番茄", Boolean.FALSE, 2, MiniappAdminController.PAGE_SIZE);

        when(client.setRecipeFeatured(12, true)).thenReturn(recipe(12, true, false));
        mvc.perform(post("/admin/miniapp/recipes/12/featured").param("featured", "true")
                        .param("featuredFilter", "false").param("keyword", "番茄").param("page", "2"))
                .andExpect(redirectedUrl("/admin/miniapp/recipes?keyword=%E7%95%AA%E8%8C%84&featured=false&page=2"));
        mvc.perform(post("/admin/miniapp/recipes/12/remove").param("featuredFilter", "true").param("page", "3"))
                .andExpect(redirectedUrl("/admin/miniapp/recipes?featured=true&page=3"));
    }

    @Test
    void feedbackLinkOpensTheMatchingReplyFormRegardlessOfListPage() throws Exception {
        when(client.feedbackById(47L)).thenReturn(feedback(47L, false));
        MiniappFeedbackMessage message = new MiniappFeedbackMessage();
        message.setId(9L);
        message.setKind("ADMIN");
        message.setImageCount(1);
        when(client.feedbackThread(47L)).thenReturn(Collections.singletonList(message));
        when(client.feedbackImage(47L, 9L, 1, true)).thenReturn(new byte[] {1, 2, 3});
        Map<String, Object> model = mvc.perform(get("/admin/miniapp/feedback").param("feedbackId", "47"))
                .andExpect(status().isOk()).andReturn().getModelAndView().getModel();
        Document page = Jsoup.parse(render("admin/admin_miniapp_feedback", model));
        assertThat(page.select("details[open] form[action='/admin/miniapp/feedback/47/reply'] textarea")).hasSize(1);
        String photo = "/admin/miniapp/feedback/47/images/9/1";
        assertThat(page.select("a[data-feedback-preview]").attr("href")).isEqualTo(photo);
        assertThat(page.select("a[data-feedback-preview] img").attr("src")).isEqualTo(photo + "/thumbnail");
        mvc.perform(get(photo + "/thumbnail")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(post("/admin/miniapp/feedback/47/reply").param("focused","true").param("reply","谢谢"))
                .andExpect(redirectedUrl("/admin/miniapp/feedback?feedbackId=47"));
        verify(client).replyFeedback(47L, "谢谢");
    }

    @Test
    void feedbackReplyPostsAndKeepsFilters() throws Exception {
        MiniappFeedback replied = feedback(5, true);
        replied.setReply("好的");
        when(client.replyFeedback(5L, "好的")).thenReturn(replied);
        mvc.perform(post("/admin/miniapp/feedback/5/reply").param("reply", "  好的 ").param("handled", "0").param("page", "2"))
                .andExpect(redirectedUrl("/admin/miniapp/feedback?handled=0&page=2"))
                .andExpect(flash().attribute("message", org.hamcrest.Matchers.containsString("已回复反馈 #5")));
        verify(client).replyFeedback(5L, "好的");
        mvc.perform(post("/admin/miniapp/feedback/5/reply").param("reply", "   "))
                .andExpect(redirectedUrl("/admin/miniapp/feedback"))
                .andExpect(flash().attribute("error", "回复内容不能为空"));
    }

    @Test
    void feedbackHandledCanReturnToTheOverview() throws Exception {
        when(client.markFeedbackHandled(anyLong())).thenReturn(feedback(5, true));
        mvc.perform(post("/admin/miniapp/feedback/5/handled").param("backTo", "overview"))
                .andExpect(redirectedUrl("/admin/miniapp"))
                .andExpect(flash().attribute("message", "反馈 #5 已标记为处理完成"));
        mvc.perform(post("/admin/miniapp/feedback/5/handled").param("handled", "0").param("page", "2"))
                .andExpect(redirectedUrl("/admin/miniapp/feedback?handled=0&page=2"));

        when(client.feedback(Boolean.TRUE, 1, MiniappAdminController.PAGE_SIZE))
                .thenReturn(page(Collections.singletonList(feedback(6, true)), 1, 20, 1));
        mvc.perform(get("/admin/miniapp/feedback").param("handled", "1"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("handled", "1"))
                .andExpect(model().attributeExists("feedbackPage"));
    }

    @Test
    void noticeSaveValidatesAndFlashes() throws Exception {
        mvc.perform(post("/admin/miniapp/notices").param("text", "  "))
                .andExpect(redirectedUrl("/admin/miniapp/notices"))
                .andExpect(flash().attribute("error", "请填写公告文字"));
        when(client.saveNotice(null, "请朋友来，各得 10 次", "invite", "INFO", null, null)).thenReturn(7L);
        mvc.perform(post("/admin/miniapp/notices").param("text", "请朋友来，各得 10 次").param("link", "invite")
                        .param("level", "INFO").param("startsAt", "").param("endsAt", ""))
                .andExpect(redirectedUrl("/admin/miniapp/notices"))
                .andExpect(flash().attribute("message", "已发布公告 #7，小程序首页最迟 5 分钟内更新"));
        when(client.saveNotice(7L, "AI 配菜", null, null, null, null))
                .thenThrow(new MiniappApiException("BAD_REQUEST", "公告里有不能出现在小程序界面上的词"));
        mvc.perform(post("/admin/miniapp/notices").param("id", "7").param("text", "AI 配菜"))
                .andExpect(redirectedUrl("/admin/miniapp/notices?edit=7"))
                .andExpect(flash().attribute("error", "公告里有不能出现在小程序界面上的词"));
        mvc.perform(post("/admin/miniapp/notices/7/online").param("online", "false").param("page", "2"))
                .andExpect(redirectedUrl("/admin/miniapp/notices?page=2"))
                .andExpect(flash().attribute("message", "公告 #7 已下线"));
        org.mockito.Mockito.verify(client).setNoticeOnline(7L, false);
    }

    private static MiniappNotice notice(long id, String text, String link, String state) {
        MiniappNotice n = new MiniappNotice();
        n.setId(id);
        n.setText(text);
        n.setLink(link);
        n.setLinkName(link == null ? null : "我邀请的朋友");
        n.setLevel("INFO");
        n.setStartsAt("10-13 18:00");
        n.setStartsAtInput("2026-10-13T18:00");
        n.setState(state);
        n.setCreatedBy("站长");
        return n;
    }

    @Test
    void allFiveTemplatesRenderWithDataAndWithTheUnavailableWarning() throws Exception {
        Map<String, Map<String, Object>> pages = previewModels();
        Map<String, Object> overview = pages.get("admin_miniapp_overview");
        Map<String, Object> users = pages.get("admin_miniapp_users");
        Map<String, Object> bans = pages.get("admin_miniapp_ipbans");
        Map<String, Object> recipes = pages.get("admin_miniapp_recipes");
        Map<String, Object> feedback = pages.get("admin_miniapp_feedback");
        Map<String, Object> orders = pages.get("admin_miniapp_orders");
        Map<String, Object> logs = pages.get("admin_miniapp_logs");
        Map<String, Object> notices = pages.get("admin_miniapp_notices");

        for (Map.Entry<String, Map<String, Object>> entry : pages.entrySet()) {
            String html = render("admin/" + entry.getKey(), entry.getValue());
            Document rendered = Jsoup.parse(html);
            assertThat(rendered.title()).as(entry.getKey()).endsWith("· 博客管理");
            // 链接里不能再套链接：浏览器会把外层 <a> 提前截断，概览第 4 张卡片的内容曾因此跑到卡片外面
            assertThat(rendered.select("a a")).as(entry.getKey() + " 不嵌套链接").isEmpty();
            String snapshotDir = System.getProperty("miniapp.snapshot.dir");
            if (snapshotDir != null) {
                java.nio.file.Files.createDirectories(java.nio.file.Paths.get(snapshotDir));
                java.nio.file.Files.write(java.nio.file.Paths.get(snapshotDir, entry.getKey() + ".html"),
                        html.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            assertThat(rendered.selectFirst("link[href='/css/extracted/admin-admin_miniapp.css']")).as(entry.getKey()).isNotNull();
            assertThat(rendered.select(".miniapp-unavailable")).as(entry.getKey() + " 正常时不显示黄色提示").isEmpty();
            assertThat(rendered.select("a.treeview-item[href='/admin/miniapp/ip-bans']")).as("侧边栏有《小程序管理》").hasSize(1);
            for (org.jsoup.nodes.Element form : rendered.select("form[method=post]")) {
                assertThat(form.select("input[name=_csrf][value=snapshot]")).as(entry.getKey() + " 每个 POST 表单都带 CSRF").hasSize(1);
            }
            String text = rendered.text();
            assertThat(text).as(entry.getKey() + " 页面文案不出现 AI 字样").doesNotContainIgnoringCase("ai ").doesNotContain("人工智能");
        }
        Document overviewPage = Jsoup.parse(render("admin/admin_miniapp_overview", overview));
        assertThat(overviewPage.text()).contains("改一改 3 次").contains("一周 4 · 请客 1").contains("文本总闸").contains("25%")
                .contains("调用 150 / 600 次").contains("搭配 2 个 · 菜单 / 冰箱 1 个");
        // 拉新漏斗：两天 + 合计三行，来源与场景明细、游客数
        assertThat(overviewPage.select(".miniapp-funnel tbody tr")).hasSize(3);
        assertThat(overviewPage.select(".miniapp-funnel").text()).contains("拉新漏斗（近 7 天）").contains("分享卡片 5").contains("搜索 2")
                .contains("单人聊天里的小程序卡片 5").contains("· 游客 2").contains("2026-10-09");
        Document usersPage = Jsoup.parse(render("admin/admin_miniapp_users", users));
        assertThat(usersPage.text()).contains("Ab12Cd34").contains("已禁用");
        assertThat(usersPage.text()).contains("游客").contains("受邀 #1").contains("（未绑定邮箱）");
        // 列表不再逐个算额度：没有 quota 时显示「-」并引导进详情
        assertThat(usersPage.text()).contains("详情里看");
        Document bansPage = Jsoup.parse(render("admin/admin_miniapp_ipbans", bans));
        assertThat(bansPage.text()).contains("自动 · 只拦注册").contains("不影响已有账号").contains("已到期").contains("永久");
        // 翻页链接保留筛选条件（关键词已编码）
        assertThat(usersPage.select(".pagination a.page-link").first().attr("href"))
                .isEqualTo("/admin/miniapp/users?page=1&keyword=xiao%20ming&status=");
        Document noticesPage = Jsoup.parse(render("admin/admin_miniapp_notices", notices));
        assertThat(noticesPage.text()).contains("修改公告 #2").contains("展示中").contains("已下线").contains("120 / 18 / 30")
                .contains("点击率 15%").contains("重新上线").contains("提醒");
        assertThat(noticesPage.select("#noticeText").attr("value")).isEqualTo("请朋友来，各得 10 次");
        assertThat(noticesPage.select("#noticeLink option[selected]").attr("value")).isEqualTo("invite");
        assertThat(noticesPage.select("input[name=id]").attr("value")).isEqualTo("2");
        assertThat(noticesPage.select("a.treeview-item[href='/admin/miniapp/notices']")).hasSize(1);
        Document ordersPage = Jsoup.parse(render("admin/admin_miniapp_orders", orders));
        assertThat(ordersPage.text()).contains("¥12.00").contains("已到账").contains("未支付").contains("已退款").contains("沙箱")
                .contains("¥36.00");
        assertThat(ordersPage.text()).contains("超时未支付").contains("已取消").contains("关闭 ");
        assertThat(ordersPage.select("form[action$=/sync]")).as("未支付和已关闭的订单能查单补发").hasSize(3);
        assertThat(ordersPage.select("a.treeview-item[href='/admin/miniapp/orders']")).as("侧边栏有订单").hasSize(1);
        Document logsPage = Jsoup.parse(render("admin/admin_miniapp_logs", logs));
        assertThat(logsPage.text()).contains("赠送权益").contains("支付到账").contains("自动封禁 IP").contains("站长").contains("1.2.3.4")
                .contains("后台").contains("支付").contains("风控");
        assertThat(logsPage.select("a.treeview-item[href='/admin/miniapp/logs']")).as("侧边栏有操作日志").hasSize(1);
        Document feedbackPage = Jsoup.parse(render("admin/admin_miniapp_feedback", feedback));
        assertThat(feedbackPage.text()).contains("谢谢反馈，按食材搜菜已经上线啦").contains("已回复").contains("用户未读").contains("继续回复");
        assertThat(feedbackPage.select("form[action$=/reply] textarea[name=reply]")).as("每条反馈都能回复").hasSize(3);
        assertThat(feedbackPage.select("form[action$=/reply] textarea[name=reply]").get(2).text()).isEmpty();
        Document recipesPage = Jsoup.parse(render("admin/admin_miniapp_recipes", recipes));
        assertThat(recipesPage.text()).contains("精选").contains("已下架");
        assertThat(recipesPage.select("form[action$=/remove]")).as("已下架的菜谱没有下架按钮").hasSize(1);

        // 服务不可用：只有黄色提示，列表区空态，不抛异常
        for (String name : new String[]{"admin_miniapp_overview", "admin_miniapp_users", "admin_miniapp_ipbans",
                "admin_miniapp_recipes", "admin_miniapp_feedback", "admin_miniapp_orders", "admin_miniapp_logs", "admin_miniapp_user", "admin_miniapp_generations"}) {
            Map<String, Object> model = new HashMap<String, Object>();
            model.put("miniappUnavailable", Boolean.TRUE);
            model.put("miniappUnavailableReason", RecipeAdminClient.UNAVAILABLE_MESSAGE + "（HTTP 404）");
            model.put("keyword", "");
            model.put("status", "");
            model.put("handled", "");
            model.put("users", MiniappPage.empty(1, 20));
            model.put("bans", MiniappPage.empty(1, 20));
            model.put("recipes", MiniappPage.empty(1, 20));
            model.put("feedbackPage", MiniappPage.empty(1, 20));
            model.put("orders", orderPage(new ArrayList<MiniappOrder>()));
            model.put("logs", MiniappPage.empty(1, 20));
            model.put("generations", MiniappPage.empty(1, 20));
            model.put("category", "");
            Document rendered = Jsoup.parse(render("admin/" + name, model));
            assertThat(rendered.select(".alert-warning.miniapp-unavailable")).as(name).hasSize(1);
            assertThat(rendered.text()).as(name).contains("小程序服务未启动或内部令牌未配置");
        }
    }

    @Test
    void ordersPageListsAndSyncRedirectsWithMessage() throws Exception {
        MiniappOrderPage result = orderPage(Collections.singletonList(order(1, "CREATED", 0)));
        when(client.orders(null, "CREATED", null, 1, MiniappAdminController.PAGE_SIZE)).thenReturn(result);
        mvc.perform(get("/admin/miniapp/orders").param("status", " CREATED "))
                .andExpect(status().isOk())
                .andExpect(view().name(MiniappAdminController.VIEW_ORDERS))
                .andExpect(model().attribute("orders", result))
                .andExpect(model().attribute("status", "CREATED"));

        when(client.syncOrder("cx2610061200abcdefghij")).thenReturn(order(1, "DELIVERED", 0));
        mvc.perform(post("/admin/miniapp/orders/cx2610061200abcdefghij/sync").param("status", "CREATED"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("message", "订单 cx2610061200abcdefghij 已到账"));

        mvc.perform(post("/admin/miniapp/orders/grant").param("userId", "7").param("productId", "vip_30d").param("note", "补偿"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/miniapp/users/7"))
                .andExpect(flash().attribute("message", "已给用户 #7 赠送「炊想月卡」"));
        org.mockito.Mockito.verify(client).grant(7L, "vip_30d", "补偿");

        // 不认识的状态值不往下传
        when(client.orders(null, null, null, 1, MiniappAdminController.PAGE_SIZE)).thenReturn(result);
        mvc.perform(get("/admin/miniapp/orders").param("status", "<x>").param("env", "9"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("status", ""))
                .andExpect(model().attribute("env", ""));
    }

    @Test
    void userDetailShowsMembershipAndRevokeRedirectsBack() throws Exception {
        com.zou.blog.service.miniapp.MiniappMembership m = new com.zou.blog.service.miniapp.MiniappMembership();
        MiniappUser u = new MiniappUser();
        u.setId(7L);
        u.setUsername("cook7");
        u.setEmail("c@example.com");
        u.setStatus(1);
        m.setUser(u);
        Map<String,Object> kitchen = new HashMap<>();
        kitchen.put("shared",false);kitchen.put("spaceId",7L);kitchen.put("familyMember",false);
        kitchen.put("profiles",2);kitchen.put("profileLimit",2);kitchen.put("inventory",12);kitchen.put("inventoryLimit",20);
        kitchen.put("cookTrialAvailable",true);kitchen.put("usage",Collections.emptyList());u.setKitchen(kitchen);
        MiniappUser.Quota q = new MiniappUser.Quota();
        q.setRemaining(15);
        q.setFreeRemaining(0);
        q.setLimit(1);
        q.setPackCredits(15);
        m.setQuota(q);
        com.zou.blog.service.miniapp.MiniappMembership.Entitlement e = new com.zou.blog.service.miniapp.MiniappMembership.Entitlement();
        e.setId(3L);
        e.setProductName("搭配次数15次");
        e.setKind("PACK");
        e.setCredits(15);
        e.setUsed(0L);
        e.setActive(true);
        m.getEntitlements().add(e);
        com.zou.blog.service.miniapp.MiniappMembership.Activity party = new com.zou.blog.service.miniapp.MiniappMembership.Activity();
        party.setId(11L);
        party.setStatus("DONE");
        party.setKind("PARTY");
        party.setTitle("八人周末家宴");
        party.setDays(1);
        party.setServings(8);
        com.zou.blog.service.miniapp.MiniappMembership.Activity week = new com.zou.blog.service.miniapp.MiniappMembership.Activity();
        week.setId(12L);
        week.setStatus("DONE");
        week.setDays(7);
        week.setServings(2);
        m.getMenus().add(party);
        m.getMenus().add(week);
        when(client.membership(7L)).thenReturn(m);
        when(client.orders(7L, null, null, 1, 10)).thenReturn(orderPage(new ArrayList<MiniappOrder>()));
        when(client.generations(7L, 1, 10)).thenReturn(MiniappPage.<com.zou.blog.service.miniapp.MiniappGeneration>empty(1, 10));
        mvc.perform(get("/admin/miniapp/users/7"))
                .andExpect(status().isOk())
                .andExpect(view().name(MiniappAdminController.VIEW_USER))
                .andExpect(model().attribute("membership", m));

        when(client.revoke(3L, "后台收回")).thenReturn(m);
        mvc.perform(post("/admin/miniapp/users/7/entitlements/3/revoke").param("note", "后台收回"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/miniapp/users/7"))
                .andExpect(flash().attribute("message", "已收回权益 #3，现在可用 15 次"));

        Map<String, Object> model = new HashMap<String, Object>();
        model.put("userId", 7L);
        model.put("membership", m);
        model.put("userOrders", new ArrayList<MiniappOrder>());
        Document page = Jsoup.parse(render("admin/admin_miniapp_user", model));
        assertThat(page.text()).contains("cook7").contains("现在可用").contains("15").contains("搭配次数15次").contains("已用 0 / 15");
        assertThat(page.text()).contains("厨房权益与实际用量").contains("尚未使用").contains("2 / 2").contains("个人功能额度");
        assertThat(page.text()).contains("八人周末家宴").contains("请客 · 8 位").contains("7 天菜单").contains("7 天 · 2 人份");
        assertThat(page.select("form[action=/admin/miniapp/users/7/entitlements/3/revoke]")).hasSize(1);
    }

    @Test
    void generationsPageFiltersByWhitelistedStatusAndUser() throws Exception {
        MiniappPage<com.zou.blog.service.miniapp.MiniappGeneration> result = MiniappPage.empty(1, 20);
        when(client.generations(7L, "FAILED", 1, MiniappAdminController.PAGE_SIZE)).thenReturn(result);
        mvc.perform(get("/admin/miniapp/generations").param("status", " failed ").param("userId", "7"))
                .andExpect(status().isOk())
                .andExpect(view().name(MiniappAdminController.VIEW_GENERATIONS))
                .andExpect(model().attribute("generations", result))
                .andExpect(model().attribute("status", "FAILED"));
        when(client.generations(null, null, 1, MiniappAdminController.PAGE_SIZE)).thenReturn(result);
        mvc.perform(get("/admin/miniapp/generations").param("status", "<x>"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("status", ""));
    }

    @Test
    void logsPagePassesFiltersToClient() throws Exception {
        MiniappPage<MiniappAdminLog> result = page(Collections.singletonList(adminLog(1, "PAY", "系统", "支付到账")), 1, 20, 1);
        when(client.logs("PAY", "cx123", 1, MiniappAdminController.PAGE_SIZE)).thenReturn(result);
        mvc.perform(get("/admin/miniapp/logs").param("category", " PAY ").param("keyword", " cx123 "))
                .andExpect(status().isOk())
                .andExpect(view().name(MiniappAdminController.VIEW_LOGS))
                .andExpect(model().attribute("logs", result))
                .andExpect(model().attribute("category", "PAY"))
                .andExpect(model().attribute("keyword", "cx123"));
    }

    // ---------------------------------------------------------------- 假数据

    /** Shared realistic fixtures for optional localhost visual acceptance. */
    static Map<String, Map<String, Object>> previewModels() {
        Map<String, Map<String, Object>> pages = new HashMap<String, Map<String, Object>>();

        Map<String, Object> overview = new HashMap<String, Object>();
        MiniappOverview numbers = new MiniappOverview();
        Map<String,Object> kitchenSummary = new HashMap<>();
        kitchenSummary.put("cooked24h",28);kitchenSummary.put("trial24h",4);kitchenSummary.put("photo24h",12);kitchenSummary.put("sharingKitchens",8);
        numbers.setKitchen(kitchenSummary);
        numbers.setUsers(120);
        numbers.setFeedbackOpen(2);
        numbers.setImageEnabled(true);
        overview.put("overview", numbers);
        overview.put("recentFeedback", Arrays.asList(feedback(1, false), feedback(2, false)));
        numbers.setUsersToday(4);
        numbers.setActiveUsers24h(4);
        numbers.setGenerations24h(15);
        numbers.setBilledText24h(5);
        numbers.setImages24h(5);
        numbers.setRecipes(5);
        numbers.setRecipesReady(5);
        numbers.setBannedIps(1);
        numbers.setAdapt24h(3);
        numbers.setMenus24h(5);
        numbers.setWeekMenus24h(4);
        numbers.setPartyMenus24h(1);
        numbers.setWindowHours(24);
        numbers.setUpstreamCalls24h(150);
        numbers.setGlobalWindowLimit(600);
        numbers.setUpstreamPercent(25);
        numbers.setTextQueueSize(2);
        numbers.setMemberQueueSize(1);
        overview.put("recentGenerations", Arrays.asList(generation(1), generation(2), generation(3)));
        overview.put("funnel", funnel());
        pages.put("admin_miniapp_overview", overview);

        Map<String, Object> users = new HashMap<String, Object>();
        MiniappUser guest = user(5, true);
        guest.setGuest(true);
        guest.setEmail(null);
        guest.setInvitedBy(1L);
        users.put("users", page(Arrays.asList(user(1, true), user(2, false), user(3, true), user(4, true), guest), 2, 20, 180));
        users.put("keyword", "xiao ming");
        users.put("status", "");
        users.put("tempPassword", "Ab12Cd34");
        users.put("tempPasswordUserId", 1L);
        pages.put("admin_miniapp_users", users);

        Map<String, Object> bans = new HashMap<String, Object>();
        MiniappIpBan auto = new MiniappIpBan();
        auto.setId(1L);
        auto.setIp("1.2.3.4");
        auto.setSource("AUTO");
        auto.setReason("24 小时内注册账号超过 3 个");
        auto.setAffectedUsers(4);
        auto.setBannedAt("2026-10-05T10:00:00.000+08:00");
        auto.setExpiresAt("2026-10-06T10:00:00.000+08:00");
        auto.setActive(false);
        MiniappIpBan manual = new MiniappIpBan();
        manual.setId(2L);
        manual.setIp("2001:db8::1");
        manual.setSource("ADMIN");
        manual.setCreatedBy("admin");
        bans.put("bans", page(Arrays.asList(auto, manual), 1, 20, 2));
        pages.put("admin_miniapp_ipbans", bans);

        Map<String, Object> recipes = new HashMap<String, Object>();
        recipes.put("recipes", page(Arrays.asList(recipe(1, true, false), recipe(2, false, true)), 1, 20, 2));
        recipes.put("keyword", "");
        pages.put("admin_miniapp_recipes", recipes);

        Map<String, Object> feedback = new HashMap<String, Object>();
        MiniappFeedback replied = feedback(3, true);
        replied.setReply("谢谢反馈，按食材搜菜已经上线啦");
        replied.setRepliedAt("2026-10-08T09:00:00.000+08:00");
        replied.setReplyRead(false);
        feedback.put("feedbackPage", page(Arrays.asList(feedback(1, false), feedback(2, true), replied), 1, 20, 3));
        feedback.put("handled", "0");
        pages.put("admin_miniapp_feedback", feedback);

        Map<String, Object> orders = new HashMap<String, Object>();
        MiniappOrder expired = order(4, "EXPIRED", 0);
        expired.setUpdatedAt("2026-10-06T14:00:00.000+08:00");
        orders.put("orders", orderPage(Arrays.asList(order(1, "DELIVERED", 0), order(2, "CREATED", 1), order(3, "REFUNDED", 0),
                expired, order(5, "CANCELLED", 0))));
        orders.put("status", "");
        pages.put("admin_miniapp_orders", orders);

        Map<String, Object> logs = new HashMap<String, Object>();
        logs.put("logs", page(Arrays.asList(adminLog(1, "ADMIN", "站长", "赠送权益"), adminLog(2, "PAY", "系统", "支付到账"),
                adminLog(3, "RISK", "系统", "自动封禁 IP")), 1, 20, 3));
        logs.put("category", "");
        logs.put("keyword", "小明");
        pages.put("admin_miniapp_logs", logs);

        Map<String, Object> notices = new HashMap<String, Object>();
        MiniappNotice showing = notice(2, "请朋友来，各得 10 次", "invite", "SHOWING");
        showing.setViews(120L);
        showing.setTaps(18L);
        showing.setCloses(30L);
        MiniappNotice off = notice(1, "今晚出菜会慢一点", null, "OFFLINE");
        off.setLevel("WARN");
        notices.put("notices", page(Arrays.asList(showing, off), 1, 20, 2));
        java.util.Map<String, String> links = new java.util.LinkedHashMap<String, String>();
        links.put("invite", "我邀请的朋友");
        links.put("vip", "会员与次数包");
        notices.put("links", links);
        notices.put("editing", showing);
        pages.put("admin_miniapp_notices", notices);

        return pages;
    }

    private static MiniappAdminLog adminLog(long id, String category, String actor, String action) {
        MiniappAdminLog l = new MiniappAdminLog();
        l.setId(id);
        l.setCategory(category);
        l.setActor(actor);
        l.setAction(action);
        l.setTarget("用户 xiaoming（#7）");
        l.setDetail("vip_30d，备注：补偿");
        l.setIp("ADMIN".equals(category) ? "1.2.3.4" : null);
        l.setCreatedAt("2026-10-06T12:34:26.000+08:00");
        return l;
    }

    private static MiniappOrder order(long id, String status, int env) {
        MiniappOrder o = new MiniappOrder();
        o.setId(id);
        o.setOutTradeNo("cx261006120000abcdef" + id);
        o.setUserId(7L);
        o.setUsername("xiaoming");
        o.setProductId("vip_30d");
        o.setProductName("炊想月卡");
        o.setPriceFen(1200);
        o.setEnv(env);
        o.setStatus(status);
        o.setCreatedAt("2026-10-06T12:00:00.000+08:00");
        if (!"CREATED".equals(status)) o.setDeliveredAt("2026-10-06T12:01:00.000+08:00");
        return o;
    }

    private static MiniappOrderPage orderPage(List<MiniappOrder> items) {
        MiniappOrderPage p = new MiniappOrderPage();
        p.setPage(page(items, 1, 20, items.size()));
        p.setRevenueFen24h(1200);
        p.setRevenueFen30d(3600);
        return p;
    }

    private static <T> MiniappPage<T> page(List<T> items, int pageNum, int size, long total) {
        return new MiniappPage<T>(new ArrayList<T>(items), pageNum, size, total, 0);
    }

    private static MiniappUser user(long id, boolean enabled) {
        MiniappUser u = new MiniappUser();
        u.setId(id);
        u.setUsername("xiaoming" + id);
        u.setNickname("小明" + id);
        u.setEmail("xiaoming" + id + "@example.com");
        u.setPhone(enabled ? "13800001234" : null);
        u.setRegisterIp("110.52.132.78");
        u.setLastLoginIp("110.52.132.79");
        u.setStatus(enabled ? 1 : 0);
        u.setDisabledReason(enabled ? null : "IP_BAN");
        u.setCreatedAt("2026-10-05T08:12:00.000+08:00");
        u.setLastLoginAt(enabled ? "2026-10-05T09:12:00.000+08:00" : null);
        u.setBilled24h(1);
        u.setFavorites(3);
        return u;
    }

    private static MiniappRecipe recipe(long id, boolean featured, boolean deleted) {
        MiniappRecipe r = new MiniappRecipe();
        r.setId(id);
        r.setTitle("番茄炒蛋 " + id);
        r.setDishName("番茄炒蛋");
        r.setCuisine("家常");
        r.setImageStatus(deleted ? "FAILED" : "READY");
        r.setImageUrl(deleted ? null : "https://assets.example.com/recipe/202610/" + id + "-abcdefgh.jpg");
        r.setFeatured(featured);
        r.setDeleted(deleted);
        r.setViewCount(12);
        r.setFavoriteCount(3);
        r.setCreatedBy(7L);
        r.setCreatedAt("2026-10-04T22:30:00.000+08:00");
        return r;
    }

    private static MiniappFeedback feedback(long id, boolean handled) {
        MiniappFeedback f = new MiniappFeedback();
        f.setId(id);
        f.setUserId(7L);
        f.setUsername("xiaoming");
        f.setRecipeId(id % 2 == 0 ? 12L : null);
        f.setContent("希望能加一个 <按食材搜菜> 的入口，\n另外步骤计时很好用。");
        f.setContact(id % 2 == 0 ? "wx: xiaoming" : null);
        f.setHandled(handled);
        f.setCreatedAt("2026-10-05T07:00:00.000+08:00");
        return f;
    }

    private static MiniappGeneration generation(long id) {
        MiniappGeneration g = new MiniappGeneration();
        g.setId(id);
        g.setUserId(7L);
        g.setUsername("xiaoming");
        g.setMode(id % 2 == 0 ? "RANDOM" : "SEARCH");
        g.setInputText("一个特别特别长的菜名用来检查省略号是否生效番茄炒蛋");
        g.setBilled(true);
        g.setStatus(id % 2 == 0 ? "CACHE_HIT" : "OK");
        g.setLatencyMs(12345);
        g.setClientIp("110.52.132.78");
        g.setCreatedAt("2026-10-05T09:30:00.000+08:00");
        return g;
    }

    private static String render(String template, Map<String, Object> variables) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new ThSysDialect());
        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        User admin = new User();
        admin.setUserId(1);
        admin.setUserName("admin");
        admin.setUserDisplayName("站长");
        request.getSession().setAttribute("user_session", admin);
        WebContext context = new WebContext(JavaxServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), Locale.ROOT);
        context.setVariable("csrfToken", "snapshot");
        context.setVariable("csrfParamName", "_csrf");
        context.setVariable("csrfHeaderName", "X-CSRF-TOKEN");
        for (Map.Entry<String, Object> entry : variables.entrySet()) {
            context.setVariable(entry.getKey(), entry.getValue());
        }
        String rendered=engine.process(template, context);
        String output=System.getProperty("miniapp.qa.output");
        if (output!=null && !Boolean.TRUE.equals(variables.get("miniappUnavailable"))) {
            try { java.nio.file.Path directory=java.nio.file.Paths.get(output);java.nio.file.Files.createDirectories(directory);
                java.nio.file.Files.write(directory.resolve(template.substring(template.lastIndexOf('/')+1)+".html"),rendered.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch(java.io.IOException e) { throw new IllegalStateException(e); }
        }
        return rendered;
    }

    private static Map<String, Object> funnelRow(String date, long launch, long newUsers, long guests) {
        Map<String, Object> m = new java.util.LinkedHashMap<String, Object>();
        m.put("date", date);
        m.put("launch", launch);
        m.put("home", launch);
        m.put("recipe", launch / 2);
        m.put("search", 1L);
        m.put("tapGenerate", launch / 2);
        m.put("loginWall", 1L);
        m.put("guestFail", 0L);
        m.put("genOk", newUsers);
        m.put("registerOk", 1L);
        m.put("share", 2L);
        m.put("newUsers", newUsers);
        m.put("stillGuests", guests);
        m.put("invited", 1L);
        m.put("newUsersWithResult", newUsers);
        return m;
    }

    private static Map<String, Object> funnel() {
        Map<String, Object> f = new java.util.LinkedHashMap<String, Object>();
        f.put("days", Arrays.asList(funnelRow("2026-10-09", 6, 3, 2), funnelRow("2026-10-08", 2, 1, 0)));
        f.put("total", funnelRow("合计", 8, 4, 2));
        Map<String, Object> share = new java.util.LinkedHashMap<String, Object>();
        share.put("channel", "分享卡片");
        share.put("devices", 5L);
        Map<String, Object> search = new java.util.LinkedHashMap<String, Object>();
        search.put("channel", "搜索");
        search.put("devices", 2L);
        f.put("channels", Arrays.asList(share, search));
        Map<String, Object> scene = new java.util.LinkedHashMap<String, Object>();
        scene.put("scene", 1007);
        scene.put("label", "单人聊天里的小程序卡片");
        scene.put("devices", 5L);
        f.put("scenes", Collections.singletonList(scene));
        return f;
    }
}
