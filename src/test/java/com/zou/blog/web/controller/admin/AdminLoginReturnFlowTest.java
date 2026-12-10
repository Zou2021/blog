package com.zou.blog.web.controller.admin;

import com.zou.blog.config.WebMvcConfig;
import com.zou.blog.model.domain.User;
import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.service.*;
import com.zou.blog.util.PasswordHashUtil;
import com.zou.blog.web.interceptor.*;
import com.zou.blog.web.support.AdminReturnTarget;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import javax.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.URLEncoder;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real controller, session rotation, mapping registry and production interceptor ordering. No database/network. */
class AdminLoginReturnFlowTest {
    MockMvc mvc;
    AdminReturnTarget targets;
    User user;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() throws Exception {
        ObjectProvider<RequestMappingHandlerMapping> provider = mock(ObjectProvider.class);
        targets = new AdminReturnTarget(provider);
        AdminController controller = new AdminController();
        UserService users = mock(UserService.class);
        user = new User(); user.setUserId(1); user.setUserName("tester");
        user.setUserPwd(PasswordHashUtil.encode("test-only-password"));
        when(users.findByUserName("tester")).thenReturn(user);
        ReflectionTestUtils.setField(controller, "userService", users);
        ReflectionTestUtils.setField(controller, "adminReturnTarget", targets);
        ReflectionTestUtils.setField(controller, "logService", mock(LogService.class));
        ReflectionTestUtils.setField(controller, "request", mock(HttpServletRequest.class, call -> {
            if (call.getMethod().getName().equals("toString")) return "current servlet request";
            return call.getMethod().invoke(((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest(), call.getArguments());
        }));
        com.zou.blog.security.AdminIpProtection guard=mock(com.zou.blog.security.AdminIpProtection.class);
        when(guard.authenticated(anyString())).thenReturn(true);
        ReflectionTestUtils.setField(controller, "adminIpProtection", guard);
        WebMvcConfig config = new WebMvcConfig();
        ReflectionTestUtils.setField(config, "loginAuthenticator", new LoginInterceptor(targets));
        ReflectionTestUtils.setField(config, "csrfInterceptor", new CsrfInterceptor());
        IndexInterceptor index = mock(IndexInterceptor.class);
        InstallInterceptor install = mock(InstallInterceptor.class);
        when(index.preHandle(any(), any(), any())).thenReturn(true);
        when(install.preHandle(any(), any(), any())).thenReturn(true);
        ReflectionTestUtils.setField(config, "indexInterceptor", index);
        ReflectionTestUtils.setField(config, "installInterceptor", install);
        InterceptorRegistry registry = new InterceptorRegistry(); config.addInterceptors(registry);
        List<HandlerInterceptor> interceptors = (List<HandlerInterceptor>) ReflectionTestUtils.invokeMethod(registry, "getInterceptors");
        mvc = MockMvcBuilders.standaloneSetup(controller, new Pages())
                .addInterceptors(interceptors.toArray(new HandlerInterceptor[0])).build();
        when(provider.getObject()).thenReturn(mvc.getDispatcherServlet().getWebApplicationContext()
                .getBean(RequestMappingHandlerMapping.class));
    }

    @Controller
    static class Pages {
        @GetMapping("/admin/miniapp/feedback") public String feedback() { return "admin/admin_miniapp_feedback"; }
        @GetMapping("/admin/comments") public String comments() { return "admin/admin_comments"; }
        @GetMapping("/admin/article/edit") public String editor() { return "admin/admin_edit_article"; }
        @GetMapping("/admin/miniapp/users/{id}") public String user() { return "admin/admin_miniapp_user"; }
        @PostMapping("/admin/comments/remove") @ResponseBody public JsonResult remove() { return new JsonResult(true, "ok"); }
        @GetMapping("/admin/comments/data") @ResponseBody public String data() { return "{}"; }
    }

    MockHttpSession loginPage(String target) throws Exception {
        return (MockHttpSession) mvc.perform(get("/admin/login").param("returnTo", target))
                .andExpect(status().isOk()).andReturn().getRequest().getSession();
    }

    @Test
    void expiredDocumentKeepsPathAndEncodedFilters() throws Exception {
        String path = "/admin/comments?page=3&status=2&keyword=%E6%B5%8B%E8%AF%95&q=C%2B%2B";
        mvc.perform(get(URI.create(path)).accept("text/html"))
                .andExpect(status().isFound()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(redirectedUrl("/admin/login?returnTo=" + URLEncoder.encode(path, "UTF-8")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin/comments?page=3&status=2#comment-123", "/admin/miniapp/feedback?feedbackId=47"})
    void loginReturnsPageQueryAndAnchorAndRotatesSession(String target) throws Exception {
        MockHttpSession session = loginPage(target); String oldId = session.getId();
        mvc.perform(post("/admin/getLogin").session(session)
                        .param("_csrf", (String) session.getAttribute("csrfToken"))
                        .param("userName", "tester").param("userPwd", "test-only-password").param("returnTo", target))
                .andExpect(status().isOk()).andExpect(jsonPath("$.flag").value(true))
                .andExpect(jsonPath("$.data.redirectUrl").value(target));
        assertThat(session.getId()).isNotEqualTo(oldId);
        assertThat(session.getAttribute(MaydayConst.USER_SESSION_KEY)).isSameAs(user);
    }

    @Test
    void independentLoginTabsDoNotOverwriteEachOthersTargets() throws Exception {
        MockHttpSession session = loginPage("/admin/comments?page=3");
        mvc.perform(get("/admin/login").session(session).param("returnTo", "/admin/article/edit?article_id=42"))
                .andExpect(model().attribute("adminReturnTo", "/admin/article/edit?article_id=42"));
        mvc.perform(post("/admin/getLogin").session(session).param("_csrf", (String)session.getAttribute("csrfToken"))
                        .param("userName", "tester").param("userPwd", "test-only-password").param("returnTo", "/admin/comments?page=3"))
                .andExpect(jsonPath("$.data.redirectUrl").value("/admin/comments?page=3"));
        mvc.perform(get("/admin/login").session(session).param("returnTo", "/admin/article/edit?article_id=42"))
                .andExpect(redirectedUrl("/admin/article/edit?article_id=42"));
    }

    @ParameterizedTest
    @ValueSource(strings={"https://evil.example/", "//evil.example/admin", "/\\evil.example", "/admin/../links",
            "/admin/%2e%2e/links", "/admin/%252e%252e/links", "/admin//evil.example", "/admin;ignored/comments",
            "/administrator", "/admin/login", "/admin/getLogin", "/admin/exitLogon", "/admin/comments/remove",
            "/admin/comments/data", "/admin/session/status", "/admin/not-a-page", "/admin/comments?x=%0d%0aLocation:evil", "javascript:alert(1)"})
    void untrustedNonPageAndMutatingTargetsFallBack(String target) throws Exception {
        mvc.perform(get("/admin/login").param("returnTo", target))
                .andExpect(status().isOk()).andExpect(model().attribute("adminReturnTo", "/admin/index"));
    }

    @Test
    void freshExpiredAjaxIs401BeforeObsoleteCsrfIsChecked() throws Exception {
        mvc.perform(post("/admin/comments/remove").header("X-Requested-With", "XMLHttpRequest").param("_csrf", "expired"))
                .andExpect(status().isUnauthorized()).andExpect(header().string("X-Admin-Login-Required", "1"))
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));
        mvc.perform(get("/admin/comments/data").accept("application/json"))
                .andExpect(status().isUnauthorized()).andExpect(content().contentTypeCompatibleWith("application/json"));
        mvc.perform(get("/admin/comments/data").header("Sec-Fetch-Dest", "empty").accept("*/*"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));
    }

    @Test
    void authenticatedWritesStillRequireCsrfAndLoginAlsoRequiresCsrf() throws Exception {
        MockHttpSession session = loginPage("/admin/comments");
        session.setAttribute(MaydayConst.USER_SESSION_KEY, user);
        mvc.perform(post("/admin/comments/remove").session(session).accept("application/json"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/getLogin").param("userName", "tester").param("userPwd", "test-only-password").accept("application/json"))
                .andExpect(status().isForbidden());
    }

    @Test
    void expiredFormReturnsToItsOwnPageButDoesNotTrustAnExternalReferrer() throws Exception {
        mvc.perform(post("/admin/comments/remove").header("Referer", "http://localhost/admin/comments?page=2"))
                .andExpect(redirectedUrl("/admin/login?returnTo=%2Fadmin%2Fcomments%3Fpage%3D2"));
        mvc.perform(post("/admin/comments/remove").header("Referer", "https://evil.example/admin/comments"))
                .andExpect(redirectedUrl("/admin/login?returnTo=%2Fadmin%2Findex"));
        mvc.perform(post("/admin/comments/remove").header("Referer", "https://localhost/admin/comments?page=4"))
                .andExpect(redirectedUrl("/admin/login?returnTo=%2Fadmin%2Fcomments%3Fpage%3D4"));
    }

    @Test
    void sessionProbeCanRefreshCsrfAfterLoggingInFromAnotherTab() throws Exception {
        MockHttpSession session = loginPage("/admin/comments");
        session.setAttribute(MaydayConst.USER_SESSION_KEY, user);
        mvc.perform(get("/admin/session/status").session(session).accept("application/json"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.flag").value(true))
                .andExpect(jsonPath("$.data.csrfToken").value(session.getAttribute("csrfToken")))
                .andExpect(header().string("Cache-Control", "no-store"));
        assertThat(targets.validate("/admin/miniapp/users/7?page=2")).isEqualTo("/admin/miniapp/users/7?page=2");
        assertThat(targets.validate("/admin/comments/")).isEqualTo("/admin/comments/");
    }
}
