package com.zou.blog.ui;

import com.zou.blog.config.thymeleaf.dialect.ThSysDialect;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.util.Commons;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring5.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JavaxServletWebApplication;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CustomPageRenderingTest {
    private static final String SLUG = "custom-page-regression";
    private static final Pattern LEGACY_COMMENT_CONSTRUCTOR =
            Pattern.compile("\\bnew\\s+(?:Gitalk|Valine)\\s*\\(");

    @Test
    void customPageRendersNativeCommentLinkWithRootAndNestedContextPaths() {
        for (String contextPath : Arrays.asList("", "/blog")) {
            String html = renderPage(contextPath, 0, Collections.emptyMap());
            Document rendered = Jsoup.parse(html);

            assertTrue(rendered.body().hasClass("airjournal-custom-page"));
            assertEquals("自定义页面渲染回归", rendered.selectFirst("h1.post-title").text());
            assertEquals("自定义正文", rendered.selectFirst("#post-content strong").text());
            Element comments = rendered.selectFirst(".page-comment-entry a");
            assertNotNull(comments, "Comments enabled at context path " + contextPath);
            assertEquals(contextPath + "/post/" + SLUG + "#comment-form", comments.attr("href"));
            assertFalse(comments.hasAttr("th:href"));
            assertTrue(rendered.text().contains("All Rights Reserved."));
            assertTrue(html.trim().endsWith("</html>"));
        }
    }

    @Test
    void customPageOmitsCommentEntryWhenCommentsAreClosed() {
        for (String contextPath : Arrays.asList("", "/blog")) {
            Document rendered = Jsoup.parse(renderPage(contextPath, 1, Collections.emptyMap()));

            assertTrue(rendered.body().hasClass("airjournal-custom-page"));
            assertTrue(rendered.select(".page-comment-entry").isEmpty());
            assertTrue(rendered.select("a[href$='#comment-form']").isEmpty());
            assertEquals("自定义正文", rendered.selectFirst("#post-content strong").text());
        }
    }

    @Test
    void customPageDoesNotSerializePrivateOptionsOrInitializeLegacyCommentClients() {
        Map<String, String> privateOptions = new LinkedHashMap<>();
        privateOptions.put("comment_gitalk_clientSecret", "FAKE_PRIVATE_GITALK_SECRET_47A1");
        privateOptions.put("comment_valine_appkey", "FAKE_PRIVATE_VALINE_KEY_82B2");
        privateOptions.put("seo_baidu_token", "FAKE_PRIVATE_BAIDU_TOKEN_93C3");
        privateOptions.put("mail_password", "FAKE_PRIVATE_MAIL_PASSWORD_64D4");
        privateOptions.put("unrelated_private_option", "FAKE_PRIVATE_UNRELATED_VALUE_15E5");

        for (String platform : Arrays.asList("gitalk", "valine")) {
            Map<String, String> options = new LinkedHashMap<>(privateOptions);
            options.put("platform_comment", platform);
            String html = renderPage("/blog", 0, options);
            Document rendered = Jsoup.parse(html);

            assertNotNull(rendered.selectFirst(".page-comment-entry a"));
            for (Map.Entry<String, String> option : privateOptions.entrySet()) {
                assertFalse(html.contains(option.getValue()),
                        "Private option leaked into rendered HTML: " + option.getKey());
            }
            for (Element script : rendered.select("script")) {
                assertFalse(LEGACY_COMMENT_CONSTRUCTOR.matcher(script.data()).find(),
                        "Custom pages must use native comments with platform " + platform);
            }
        }
    }

    private String renderPage(String contextPath, int commentSetting, Map<String, String> extraOptions) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new ThSysDialect());

        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        request.setContextPath(contextPath);
        request.setRequestURI(contextPath + "/" + SLUG);
        WebContext context = new WebContext(JavaxServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), Locale.ROOT);

        ArticleCustom article = new ArticleCustom();
        article.setArticleTitle("自定义页面渲染回归");
        article.setArticleUrl(SLUG);
        article.setArticleContent("<p><strong>自定义正文</strong></p>");
        article.setArticleNewstime(new Date(0));
        article.setArticlePost("page");
        article.setArticleComment(commentSetting);
        context.setVariable("article", article);

        Map<String, String> options = new LinkedHashMap<>();
        options.put("blog_url", contextPath + "/");
        options.putAll(extraOptions);
        context.setVariable("options", options);
        context.setVariable("commons", new Commons());
        context.setVariable("menus", Collections.emptyList());

        Map<String, String> weather = new LinkedHashMap<>();
        weather.put("weather", "多云");
        weather.put("temperature", "28");
        weather.put("city", "衡阳");
        weather.put("reportTime", "2026-09-06 12:00:00");
        weather.put("tomorrowWeather", "多云");
        weather.put("tomorrowLowTemperature", "22");
        weather.put("tomorrowTemperature", "30");
        context.setVariable("weather", weather);

        return engine.process("themes/pinghsu/page", context);
    }
}
