package com.zou.blog.ui;

import com.zou.blog.config.QiniuCoverProperties;
import com.zou.blog.config.thymeleaf.dialect.ThSysDialect;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.User;
import com.zou.blog.service.cover.CoverObjectLister;
import com.zou.blog.service.cover.QiniuCoverService;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring5.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JavaxServletWebApplication;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 文章缩略图选择器：弹窗页与两个文章编辑页的真实渲染结果。 */
class CoverPickerRenderingTest {

    @Test
    void chooserListsEveryCoverWithItsOriginalUrlAndMarksTheCurrentOne() {
        List<CoverObjectLister.StoredObject> objects = new ArrayList<>();
        objects.add(new CoverObjectLister.StoredObject("blog_cover/", "application/qiniu-object-manager"));
        for (int i = 1; i <= 200; i++) {
            objects.add(new CoverObjectLister.StoredObject("blog_cover/" + i + ".jpg", "image/jpeg"));
        }
        List<QiniuCoverService.Cover> covers =
                new QiniuCoverService((bucket, prefix) -> objects, new QiniuCoverProperties()).listCovers(false);

        Map<String, Object> model = new HashMap<>();
        model.put("target", "articleThumbnail");
        model.put("selected", "https://media.example.com/blog_cover/17.jpg");
        model.put("covers", covers);
        Document page = Jsoup.parse(render("admin/part/open_cover_choice", model));

        Elements items = page.select("button.cover-item");
        assertEquals(200, items.size());
        assertEquals("https://media.example.com/blog_cover/1.jpg", items.first().attr("data-url"));
        assertTrue(items.first().selectFirst("img").attr("src").endsWith("/ignore-error/1"));
        assertEquals("lazy", items.first().selectFirst("img").attr("loading"));
        Elements selected = page.select("button.cover-item.is-selected");
        assertEquals(1, selected.size());
        assertEquals("17.jpg", selected.first().attr("data-name"));
        assertEquals("articleThumbnail", page.body().attr("data-target"));
        assertTrue(page.text().contains("共 200 张"));
        Element refresh = page.selectFirst("a[href*='refresh=true']");
        assertNotNull(refresh);
        assertTrue(refresh.attr("href").startsWith("/admin/cover/choice/articleThumbnail"));
        assertNull(page.selectFirst(".cover-error"));
        // 窄屏筛选框只有 130px，长提示会被截成「如 1」。
        assertEquals("按编号筛选", page.getElementById("coverFilter").attr("placeholder"));
    }

    @Test
    void narrowScreensDropTheHintLineSoMoreCoversFitInTheDialog() throws Exception {
        String css;
        try (java.io.InputStream in = getClass().getClassLoader()
                .getResourceAsStream("static/css/extracted/part-open_cover_choice.css")) {
            assertNotNull(in);
            css = new String(org.springframework.util.StreamUtils.copyToByteArray(in),
                    java.nio.charset.StandardCharsets.UTF_8);
        }
        String narrow = css.substring(css.indexOf("@media (max-width: 480px)"));
        assertTrue(narrow.matches("(?s).*\\.cover-hint\\s*\\{\\s*display:\\s*none;.*"),
                "窄屏必须隐藏说明行，否则顶部栏占去弹窗 1/5 高度");
    }

    @Test
    void chooserShowsTheListingErrorInsteadOfAnEmptyGrid() {
        Map<String, Object> model = new HashMap<>();
        model.put("target", "articleThumbnail");
        model.put("selected", "");
        model.put("covers", Collections.emptyList());
        model.put("error", "服务器未配置七牛密钥（QINIU_ACCESS_KEY / QINIU_SECRET_KEY）");
        Document page = Jsoup.parse(render("admin/part/open_cover_choice", model));

        assertEquals(0, page.select("button.cover-item").size());
        assertTrue(page.selectFirst(".cover-error").text().contains("QINIU_ACCESS_KEY"));
        assertNull(page.selectFirst(".cover-empty"));
    }

    @Test
    void bothArticleEditorsOpenTheQiniuChooserAndKeepSavingTheSameField() {
        ArticleCustom article = new ArticleCustom();
        article.setArticleThumbnail("https://media.example.com/blog_cover/8.jpg");
        for (String template : new String[]{"admin/admin_new_article", "admin/admin_edit_article"}) {
            Map<String, Object> model = new HashMap<>();
            model.put("categorys", Collections.emptyList());
            model.put("tags", Collections.emptyList());
            model.put("articleCustom", article);
            String html = render(template, model);
            Document page = Jsoup.parse(html);

            Element input = page.getElementById("articleThumbnail");
            assertNotNull(input, template);
            assertEquals("articleThumbnail", input.attr("name"), template);
            Element button = input.parent().selectFirst("button");
            assertEquals("openCoverChoice('articleThumbnail')", button.attr("onclick"), template);
            assertTrue(html.contains("\"/admin/cover/choice/\" + target"), template);
            // 320px 屏上长标题会被截断并顶到最小化按钮；目录信息已在弹窗顶部栏里。
            assertTrue(html.contains("title: \"选择缩略图\","), template);
            assertFalse(html.contains("/admin/profile/openChoice/"), template + " 不应再指向列本地附件的旧选择器");
            assertTrue(html.trim().endsWith("</html>"), template + " 必须完整渲染");
        }
        Document edit = Jsoup.parse(render("admin/admin_edit_article", editModel(article)));
        assertEquals("https://media.example.com/blog_cover/8.jpg",
                edit.getElementById("articleThumbnail").attr("value"));
    }

    private Map<String, Object> editModel(ArticleCustom article) {
        Map<String, Object> model = new HashMap<>();
        model.put("categorys", Collections.emptyList());
        model.put("tags", Collections.emptyList());
        model.put("articleCustom", article);
        return model;
    }

    private String render(String template, Map<String, Object> variables) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new ThSysDialect());
        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        User user = new User();
        user.setUserDisplayName("admin");
        request.getSession().setAttribute("user_session", user);
        WebContext context = new WebContext(JavaxServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), Locale.ROOT);
        context.setVariable("options", new HashMap<String, String>());
        for (Map.Entry<String, Object> entry : variables.entrySet()) {
            context.setVariable(entry.getKey(), entry.getValue());
        }
        return engine.process(template, context);
    }
}
