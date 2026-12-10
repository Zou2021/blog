package com.zou.blog.ui;

import com.zou.blog.util.SeoMeta;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 留言板地址从 /about 迁到 /links 的契约。
 *
 * <p>/links 是规范地址，站内一律指向它；/about 必须继续可访问，
 * 因为十年间的外链、收藏和历史邮件里都是它。</p>
 */
class GuestbookRouteContractTest {

    @Test
    void controllerServesLinksAsCanonicalAndKeepsAboutForCompatibility() throws IOException {
        // 2026-10-13 起留言页在 IndexController，评论片段与 blogId 解析在 FrontCommentController
        String controller = readSource("src/main/java/com/zou/blog/web/controller/front/IndexController.java")
                + readSource("src/main/java/com/zou/blog/web/controller/front/FrontCommentController.java");

        assertTrue(controller.contains("@GetMapping(\"links\")"), "留言页必须响应 /links");
        // /about 仍可访问，但改为 301 到 /links（爬虫在深翻 /about?page=N，canonical 挡不住）
        assertTrue(controller.contains("@GetMapping(\"about\")")
                        && controller.contains("HttpStatus.MOVED_PERMANENTLY"),
                "/about 必须 301 到 /links");
        assertTrue(controller.contains("\"comments/links/fragment\", \"comments/about/fragment\""),
                "评论片段接口必须保留旧地址");
        assertTrue(controller.contains("\"about\".equals(blogUrl) || \"links\".equals(blogUrl)"),
                "两个 blogUrl 都要解析到留言板");
    }

    @Test
    void everyInSiteLinkPointsAtLinksNotAbout() throws IOException {
        for (String tpl : new String[]{
                "templates/themes/pinghsu/links.html",
                "templates/themes/pinghsu/index.html",
                "templates/themes/pinghsu/proverbs.html",
                "templates/error/404.html",
                "templates/error/500.html"}) {
            String html = TemplateResources.read(tpl);
            String withoutComments = html.replaceAll("(?s)<!--.*?-->", "");
            assertFalse(withoutComments.contains("/about?"), tpl + " 仍有指向 /about 的链接");
            assertFalse(withoutComments.contains("blog.example.com/about"), tpl + " 仍有 /about 绝对链接");
            assertFalse(withoutComments.contains("@{/about}"), tpl + " 仍有 @{/about}");
        }
    }

    @Test
    void notificationEmailsDeepLinkToLinks() throws IOException {
        String service = readSource("src/main/java/com/zou/blog/service/impl/aicomment/AiCommentNotifier.java");
        assertTrue(service.contains("basePath += \"/links\""), "邮件深链应指向 /links");
        assertFalse(service.contains("basePath += \"/about\""), "邮件深链不应再用 /about");
    }

    @Test
    void guestbookDeclaresCanonicalUrl() throws IOException {
        // canonical 统一由 header.html 输出，而且必须在 <head> 里：写在 <body> 里搜索引擎会忽略。
        String header = TemplateResources.read("templates/themes/pinghsu/header.html");
        int canonical = header.indexOf("rel=\"canonical\"");
        assertTrue(canonical > 0 && canonical < header.indexOf("</head>"), "canonical 应输出在 <head> 里");
        assertEquals("http://localhost:8091/links",
                SeoMeta.of("/about", Collections.emptyMap(), Collections.emptyMap()).getCanonical(),
                "/about 的 canonical 应指向 /links");
        assertEquals("http://localhost:8091/links",
                SeoMeta.of("/links", Collections.emptyMap(), Collections.emptyMap()).getCanonical());
    }

    /** 测试可能从仓库根或 blog 模块根启动，两种都兼容。 */
    private static String readSource(String path) throws IOException {
        Path file = Paths.get(path);
        if (!Files.exists(file)) {
            file = Paths.get("blog").resolve(path);
        }
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
