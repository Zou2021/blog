package com.zou.blog.ui;

import com.github.pagehelper.PageInfo;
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
import java.util.LinkedHashMap;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class ThymeleafRenderingTest {
    @Test
    void notFoundPageFullyRendersWithoutArticleWeatherOrGlobalModelAtNestedPaths() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new ThSysDialect());
        for (String contextPath : Arrays.asList("", "/blog")) {
            MockServletContext servletContext = new MockServletContext();
            MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
            request.setContextPath(contextPath);
            request.setRequestURI(contextPath + "/category/missing/2");
            WebContext context = new WebContext(JavaxServletWebApplication.buildApplication(servletContext)
                    .buildExchange(request, new MockHttpServletResponse()), Locale.ROOT);
            String html = engine.process("error/404", context);
            Document rendered = Jsoup.parse(html);
            assertEquals("404", rendered.title());
            // 10-08 按流萤重做：插画 + 404 + 搜索框 + 首页 / 归档 / 留言入口，明暗由 error-404.js 定（不再是霓虹时钟）
            assertEquals("404", rendered.selectFirst(".nf-code").text());
            assertNotNull(rendered.selectFirst("link[href='" + contextPath + "/css/extracted/error-404.css']"));
            assertNotNull(rendered.selectFirst("script[src='" + contextPath + "/js/error-404.js']"));
            assertNotNull(rendered.selectFirst("img.nf-art[src='" + contextPath + "/images/error/404.svg']"));
            assertNotNull(rendered.selectFirst("form.nf-search[action='/search'] input[name=q]"));
            assertEquals(3, rendered.select(".nf-links a").size());
            assertNull(rendered.selectFirst("script[src*='error-page-clock']"));
            assertTrue(html.trim().endsWith("</html>"));
        }
    }

    @Test
    void homePageRendersBothWeatherThemesThroughTheFooterWithRestrictedExpressions() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new ThSysDialect());

        for (String contextPath : Arrays.asList("", "/blog")) {
            for (String weatherCode : Arrays.asList("4", "99")) {
                MockServletContext servletContext = new MockServletContext();
                MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
                request.setContextPath(contextPath);
                request.setRequestURI(contextPath + "/");
                WebContext context = new WebContext(JavaxServletWebApplication.buildApplication(servletContext)
                        .buildExchange(request, new MockHttpServletResponse()), Locale.ROOT);
                Map<String, String> weather = new HashMap<>();
                weather.put("weatherCode", weatherCode);
                weather.put("weather", "99".equals(weatherCode) ? "*" : "多云");
                weather.put("temperature", "28");
                weather.put("city", "衡阳");
                weather.put("reportTime", "2026-09-05 22:00:00");
                weather.put("tomorrowWeather", "*");
                context.setVariable("weather", weather);
                context.setVariable("options", Collections.singletonMap("blog_url", contextPath + "/"));
                context.setVariable("commons", new Commons());
                context.setVariable("menus", Collections.emptyList());
                ArticleCustom article = new ArticleCustom();
                article.setArticleTitle("完整渲染回归文章");
                article.setArticleUrl("render-regression");
                article.setArticleSummary("正文摘要");
                article.setArticleNewstime(new Date(0));
                context.setVariable("articles", new PageInfo<>(Collections.singletonList(article)));

                String html = engine.process("themes/pinghsu/index", context);
                Document rendered = Jsoup.parse(html);

                Element weatherControl = rendered.selectFirst(".home-widget-weather[role=button]");
                assertNotNull(weatherControl);
                assertEquals("0", weatherControl.attr("tabindex"));
                assertEquals("false", weatherControl.attr("aria-expanded"));
                Element weatherDetails = rendered.getElementById(weatherControl.attr("aria-controls"));
                assertNotNull(weatherDetails);
                assertEquals("true", weatherDetails.attr("aria-hidden"));
                assertTrue(weatherDetails.text().contains("暂无预报"));

                for (String theme : Arrays.asList("light", "dark")) {
                    Element icon = rendered.selectFirst("img.home-weather-symbol-image-" + theme);
                    assertNotNull(icon);
                    assertEquals(contextPath + "/images/weather/seniverse/" + theme + "/" + weatherCode + "@2x.png",
                            icon.attr("src"));
                    assertFalse(icon.hasAttr("th:src"));
                }
                assertEquals(contextPath + "/post/render-regression",
                        rendered.selectFirst(".home-post-card a[href*=render-regression]").attr("href"));
                assertTrue(rendered.text().contains("完整渲染回归文章"));
                assertTrue(rendered.text().contains("All Rights Reserved."));
                // 页脚脚本按站点路径输出（InstantClick 从没初始化过，2026-10-09 连同它的回调一起删了）
                assertNotNull(rendered.selectFirst("script[src='" + contextPath + "/js/love-timer.js']"));
                assertNull(rendered.selectFirst("script[src*='instantclick']"));
                assertTrue(html.trim().endsWith("</html>"));
            }
        }
    }

    @Test
    void loginAndLoaderRenderWithThePatchedEngineAndContextPath() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        request.setContextPath("/blog");
        request.setRequestURI("/blog/admin/login");
        WebContext context = new WebContext(JavaxServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), Locale.ROOT);

        Document login = Jsoup.parse(engine.process("admin/admin_login", context));
        assertNotNull(login.selectFirst("link[href^=/blog/css/extracted/]"));
        Document loader = Jsoup.parse(engine.process("components/head", Collections.singleton("navigation"), context));
        for (Document rendered : Arrays.asList(login, loader)) {
            assertNotNull(rendered.selectFirst("link[href^=/blog/css/blog-navigation.css]"));
            assertNotNull(rendered.selectFirst("script[src^=/blog/js/site-navigation.js]"));
            assertFalse(rendered.selectFirst("link[href^=/blog/css/blog-navigation.css]").hasAttr("th:href"));
        }
    }

    @Test
    void dynamicDialogStylesAreRealPageLinksRatherThanUnprocessedScriptText() throws Exception {
        // post 的对话框样式已并入 pinghsu-post-head.css（原 pinghsu-post-1 + -4），
        // links 的并入 pinghsu-guestbook.css（原 pinghsu-links-1 / -4 / -2）。这里关心的是它必须是真 <link>，不是脚本里的文本。
        Map<String, String> dialogStyle = new LinkedHashMap<>();
        dialogStyle.put("post", "pinghsu-post-head.css");
        dialogStyle.put("links", "pinghsu-guestbook.css");

        for (Map.Entry<String, String> entry : dialogStyle.entrySet()) {
            String page = entry.getKey();
            String source = TemplateResources.read("templates/themes/pinghsu/" + page + ".html");
            Document template = Jsoup.parse(source);
            assertTrue(template.select("link").stream().anyMatch(link ->
                    link.attr("th:href").contains(entry.getValue())), page);
            for (Element script : template.select("script")) {
                assertFalse(script.data().contains("th:href=\"@{/css/extracted/"));
            }
        }
    }
}
