package com.zou.blog.ui;

import com.github.pagehelper.PageInfo;
import com.zou.blog.config.thymeleaf.dialect.ThSysDialect;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.util.Commons;
import com.zou.blog.util.SeoMeta;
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

import java.io.IOException;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * header.html 输出的 head：语言、缩放、描述、规范地址、分享卡片。
 * 用和线上一样的受限表达式引擎真正渲染一遍首页和分类页，而不是只查模板源码。
 */
class SeoHeadRenderingTest {

    @Test
    void homeHeadCarriesChineseLangZoomableViewportAndSiteDescription() {
        Map<String, Object> vars = baseVariables();
        vars.put("seo", SeoMeta.of("/", Collections.emptyMap(), options()));
        Document page = Jsoup.parse(render("themes/pinghsu/index", "/", vars));

        assertEquals("zh-CN", page.selectFirst("html").attr("lang"));
        String viewport = page.selectFirst("meta[name=viewport]").attr("content");
        assertFalse(viewport.contains("user-scalable"), viewport);
        assertFalse(viewport.contains("maximum-scale"), viewport);

        assertEquals(SeoMeta.DEFAULT_SITE_DESCRIPTION, page.selectFirst("meta[name=description]").attr("content"));
        assertEquals("首页", page.selectFirst("meta[name=keywords]").attr("content"),
                "空的标签和 SEO 关键词不应拼出 null");
        assertEquals("http://localhost:8091/", headLink(page, "canonical").attr("href"));
        assertNull(page.selectFirst("meta[name=robots]"));

        assertEquals("Mayday", meta(page, "og:title"));
        assertEquals("website", meta(page, "og:type"));
        assertEquals("http://localhost:8091/", meta(page, "og:url"));
        assertNull(page.selectFirst("meta[property=og:image]"));
        assertEquals("summary", page.selectFirst("meta[name=twitter:card]").attr("content"));
        assertEquals("/feed", headLink(page, "alternate").attr("href"));
    }

    @Test
    void categoryHeadDescribesTheCategoryAndSearchHeadIsNoindex() {
        Map<String, Object> vars = baseVariables();
        vars.put("type", "分类");
        vars.put("keywords", "Java");
        vars.put("url", "category/java");
        Map<String, Object> model = new HashMap<>(vars);
        vars.put("seo", SeoMeta.of("/category/java/1", model, options()));
        Document category = Jsoup.parse(render("themes/pinghsu/page-category", "/category/java/1", vars));

        assertEquals("zh-CN", category.selectFirst("html").attr("lang"));
        assertEquals("「Java」分类下的全部文章 · Mayday", category.selectFirst("meta[name=description]").attr("content"));
        assertEquals("Java", category.selectFirst("meta[name=keywords]").attr("content"));
        assertEquals("http://localhost:8091/category/java", headLink(category, "canonical").attr("href"));
        // 分类页的封面走 720 宽 webp 缩略图
        Element cover = category.selectFirst(".cat-card-cover img");
        assertNotNull(cover);
        assertEquals("https://media.example.com/blog_cover/115.jpg?imageMogr2/thumbnail/720x/quality/75/format/webp",
                cover.attr("src"));

        vars.put("type", "搜索");
        vars.put("keywords", "java");
        vars.put("url", "search");
        vars.put("seo", SeoMeta.of("/search", new HashMap<>(vars), options()));
        Document search = Jsoup.parse(render("themes/pinghsu/page-category", "/search", vars));
        assertEquals("noindex, follow", search.selectFirst("meta[name=robots]").attr("content"));
        assertNull(headLink(search, "canonical"));
        assertNull(search.selectFirst("meta[property=og:url]"));
    }

    @Test
    void theHeadStillRendersWhenTheInterceptorProvidedNoSeoObject() {
        // 例如错误页或 ajax 片段：没有 seo 也不能渲染失败，描述退回文章摘要或空
        Document page = Jsoup.parse(render("themes/pinghsu/index", "/", baseVariables()));
        assertNotNull(page.selectFirst("meta[name=description]"));
        assertNull(headLink(page, "canonical"));
        assertNull(page.selectFirst("meta[property=og:type]"));
    }

    @Test
    void everyPublicPageTemplateDeclaresChineseAndAllowsPinchZoom() throws IOException {
        for (String template : new String[]{"index", "post", "page", "links", "archives", "page-category", "header",
                "footer", "zxf-hq", "proverbs", "anniversary", "baby", "map", "postgraduate", "fireworks"}) {
            String source = TemplateResources.read("templates/themes/pinghsu/" + template + ".html")
                    .replaceAll("(?s)<!--.*?-->", "");
            assertTrue(source.contains("<html lang=\"zh-CN\""), template + " 应声明 lang=zh-CN");
            if (!"fireworks".equals(template)) {
                assertFalse(source.contains("user-scalable=no"), template + " 不应禁止双指缩放");
            }
        }
    }

    private static Element headLink(Document page, String rel) {
        return page.head().selectFirst("link[rel=" + rel + "]");
    }

    private static String meta(Document page, String property) {
        Element element = page.selectFirst("meta[property=" + property + "]");
        assertNotNull(element, property);
        return element.attr("content");
    }

    private static Map<String, String> options() {
        Map<String, String> options = new HashMap<>();
        options.put("blog_url", "http://localhost:8091");
        options.put("blog_name", "Mayday");
        return options;
    }

    private static Map<String, Object> baseVariables() {
        Map<String, Object> vars = new HashMap<>();
        vars.put("options", options());
        vars.put("commons", new Commons());
        vars.put("menus", Collections.emptyList());
        Map<String, String> weather = new HashMap<>();
        weather.put("weatherCode", "4");
        weather.put("weather", "多云");
        weather.put("temperature", "28");
        weather.put("city", "衡阳");
        weather.put("reportTime", "2026-09-24 10:00:00");
        weather.put("tomorrowWeather", "*");
        vars.put("weather", weather);
        ArticleCustom article = new ArticleCustom();
        article.setArticleTitle("封面文章");
        article.setArticleUrl("cover-post");
        article.setArticleSummary("摘要");
        article.setArticleNewstime(new Date(0));
        article.setArticleThumbnail("https://media.example.com/blog_cover/115.jpg");
        vars.put("articles", new PageInfo<>(Collections.singletonList(article)));
        return vars;
    }

    private static String render(String template, String uri, Map<String, Object> vars) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new ThSysDialect());
        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        request.setRequestURI(uri);
        WebContext context = new WebContext(JavaxServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), Locale.ROOT);
        vars.forEach(context::setVariable);
        return engine.process(template, context);
    }
}
