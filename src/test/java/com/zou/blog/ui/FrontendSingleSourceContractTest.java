package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-08：博客前端「改一处要改好几处」的重复实现合并成一份，这里守住别再长出第二份。
 * - 评论：文章页、留言板（六套主题）共用 comment-*.js，两页的差别只在配置脚本 comment-config-post.js / comment-config-guestbook.js 里；
 * - 浮层样式：大图、AI 审核提示、审核结果、轻提示只写在 comment-overlays.css；
 * - 新主题壳子：代码高亮、菜单开合、按钮转发、封面兜底在 theme-kit.js；
 * - 旧主题（云笺）模板改用 components/ 下的片段，不再自带一份拷贝。
 */
class FrontendSingleSourceContractTest {

    private static final Path RES = Paths.get("src/main/resources");

    @Test
    void mergedCommentScriptCopiesStayDeleted() {
        for (String gone : new String[]{"post-2", "post-7", "post-8", "post-9", "post-11",
                "links-5", "links-6", "links-7", "links-8", "links-9", "links-11", "links-12"}) {
            assertThat(Files.exists(RES.resolve("static/js/extracted/pinghsu-" + gone + ".js"))).as(gone).isFalse();
        }
    }

    @Test
    void bothCommentPagesLoadTheSameSharedScriptsAfterTheirConfig() throws IOException {
        String comments = read("templates/components/comments.html");
        for (String page : new String[]{"postCommentScripts", "guestbookCommentScripts"}) {
            String block = fragment(comments, page);
            String config = page.startsWith("post") ? "comment-config-post.js" : "comment-config-guestbook.js";
            assertThat(block).as(page).contains("commentScriptsBefore", "commentScriptsAfter", "/js/comment-main-editor.js", "/js/comment-deep-link.js");
            assertThat(block.indexOf(config)).as(page).isPositive().isLessThan(block.indexOf("commentScriptsAfter"));
        }
        assertThat(fragment(comments, "commentScriptsAfter")).contains("/js/comment-core.js", "/js/comment-replies.js");
        assertThat(fragment(comments, "commentScriptsBefore")).contains("/js/comment-toast.js", "/js/comment-emoji-catalog.js",
                "/js/comment-lightbox.js", "/js/comment-audit-core.js");
        // 旧主题两页也走同一个片段
        assertThat(read("templates/themes/pinghsu/post.html")).contains("components/comments :: postCommentScripts")
                .doesNotContain("/js/comment-core.js");
        assertThat(read("templates/themes/pinghsu/links.html")).contains("components/comments :: guestbookCommentScripts")
                .doesNotContain("/js/comment-core.js");
    }

    @Test
    void pageConfigsOnlyDescribeTheDifferences() throws IOException {
        for (String config : new String[]{"comment-config-post.js", "comment-config-guestbook.js"}) {
            String js = read("static/js/" + config);
            assertThat(js).as(config).contains("window.BlogCommentConfig = {", "requireQq:", "replyEditor:")
                    .doesNotContain("function reply(", "emojiFileNames", "function pollCommentStatus", "function loadReplies");
        }
        // 表情清单只有一份
        int lists = 0;
        try (java.util.stream.Stream<Path> files = Files.walk(RES.resolve("static/js"))) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".js") && !p.toString().endsWith(".min.js"))::iterator) {
                if (new String(Files.readAllBytes(file), StandardCharsets.UTF_8).contains("'goutou', 'image_emoticon88@2x'")) lists++;
            }
        }
        assertThat(lists).isEqualTo(1);
    }

    @Test
    void overlayStylesLiveInOneFileLoadedBeforeEachHost() throws IOException {
        String overlays = read("static/css/comment-overlays.css");
        assertThat(overlays).contains("#lightbox {", ".ai-audit-toast", ".audit-result-modal", ".error-toast", ".success-toast");
        for (String host : new String[]{"static/css/extracted/pinghsu-post-head.css", "static/css/extracted/pinghsu-guestbook.css",
                "static/css/themes/shared/components.css"}) {
            assertThat(read(host)).as(host).doesNotContainPattern("(?m)^\\s*#lightbox \\{")
                    .doesNotContainPattern("(?m)^\\s*\\.error-toast \\{").doesNotContainPattern("(?m)^\\s*\\.audit-result-modal \\{");
        }
        String[][] pages = {{"templates/themes/pinghsu/post.html", "extracted/pinghsu-post-head.css"},
                {"templates/admin/part/article_preview.html", "extracted/pinghsu-post-head.css"},
                {"templates/themes/pinghsu/links.html", "extracted/pinghsu-guestbook.css"},
                {"templates/components/head.html", "themes/shared/components.css"}};
        for (String[] page : pages) {
            String html = read(page[0]);
            int host = html.indexOf("th:href=\"@{/css/" + page[1] + "}\"");
            assertThat(host).as(page[0]).isPositive();
            assertThat(html.indexOf("th:href=\"@{/css/comment-overlays.css}\"")).as(page[0]).isPositive().isLessThan(host);
        }
    }

    @Test
    void newThemesShareOneShellKit() throws IOException {
        String kit = read("static/js/themes/theme-kit.js");
        assertThat(kit).contains("window.ThemeKit = {", "function mobileNav(", "function forward(", "function dropBrokenImages(", "function scrollClass(");
        String head = read("templates/components/head.html");
        assertThat(head.indexOf("/js/themes/theme-kit.js")).isPositive();
        for (String theme : new String[]{"firefly", "paper", "pictorial", "bento", "galaxy"}) {
            String js = read("static/js/themes/" + theme + ".js");
            assertThat(js).as(theme).contains("ThemeKit.onReady(")
                    .doesNotContain("function onReady(", "document.getElementById('blog-theme-toggle')", "window.show_date_time",
                            "document.createElement('div');\n            scrim");
        }
    }

    @Test
    void legacyThemeTemplatesUseTheSharedFragments() throws IOException {
        String post = read("templates/themes/pinghsu/post.html");
        for (String fragment : new String[]{"comments :: auditToast", "comments :: lightbox", "article :: toc", "article :: readingActions",
                "article :: reward", "article :: shareModal", "article :: aiChat", "article :: articleScripts",
                "chrome :: backToTop"}) {
            assertThat(post).as(fragment).contains("~{components/" + fragment + "}");
        }
        assertThat(post).doesNotContain("id=\"ai-audit-toast\"", "id=\"lightbox\"", "id=\"shareImageModal\"", "id=\"aiChatWidget\"");
        String links = read("templates/themes/pinghsu/links.html");
        assertThat(links).contains("~{components/comments :: auditToast}", "~{components/comments :: lightbox}",
                "~{components/guestbook :: danmakuWall}", "~{components/chrome :: backToTop}")
                .doesNotContain("id=\"ai-audit-toast\"", "id=\"lightbox\"", "id=\"message-danmaku-wall\"");
        assertThat(read("templates/themes/pinghsu/index.html")).contains("~{components/home :: projects}", "~{components/home :: miniProgramOverlay}",
                "~{components/home :: homeScripts}").doesNotContain("id=\"home-mini-program-dialog\"");
        assertThat(read("templates/themes/pinghsu/footer.html")).contains("~{components/chrome :: dailyQuote}", "~{components/chrome :: loveTimer}",
                "~{components/chrome :: copyright}");
        assertThat(read("templates/themes/pinghsu/page-category.html")).contains("/js/themes/search-highlight.js")
                .doesNotContain("function highlightKeyword");
    }

    /** 2026-10-09：编号命名的 js/extracted/ 改成按功能命名；同一件事只在一个脚本里做。 */
    @Test
    void pageScriptsAreNamedByWhatTheyDoAndEachJobHasOneOwner() throws IOException {
        assertThat(Files.exists(RES.resolve("static/js/extracted"))).isFalse();
        assertThat(Files.exists(RES.resolve("static/js/instantclick.min.js"))).isFalse();
        int quoteFetchers = 0, timerOwners = 0, backToTopTogglers = 0, instantClick = 0, caretInserters = 0;
        try (java.util.stream.Stream<Path> files = Files.walk(RES.resolve("static/js"))) {
            for (Path file : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".js") && !p.toString().endsWith(".min.js"))::iterator) {
                String js = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                if (js.contains("'/api/daily-quote'")) quoteFetchers++;
                if (js.contains("getElementById('side-love-time')") || js.contains("'side-love-time'")) timerOwners++;
                if (js.matches("(?s).*(?:scrollToTopBtn|scrollTopBtn|scrollButton|backToTopBtn|button|target)\\.classList\\.(?:add|toggle)\\('visible'.*")
                        && js.contains("scroll-to-top-btn")) backToTopTogglers++;
                if (js.contains("InstantClick.on(")) instantClick++;
                if (js.contains("range.insertNode(node)")) caretInserters++;
            }
        }
        assertThat(quoteFetchers).as("每日一句只取一次（daily-quote.js）").isEqualTo(1);
        assertThat(timerOwners).as("在一起计时只有 love-timer.js").isEqualTo(1);
        assertThat(backToTopTogglers).as("返回顶部的显隐只由 back-to-top.js 管").isEqualTo(1);
        assertThat(instantClick).as("InstantClick 从未初始化，不再挂回调").isZero();
        assertThat(caretInserters).as("编辑框插入只有 comment-editable.js").isEqualTo(1);
        String footer = read("templates/themes/pinghsu/footer.html");
        assertThat(footer).contains("/js/love-timer.js", "/js/daily-quote.js", "/js/back-to-top.js")
                .doesNotContain("instantclick", "directory-content", "onload=");
        assertThat(read("templates/components/chrome.html")).contains("/js/love-timer.js", "/js/daily-quote.js", "/js/back-to-top.js");
    }

    private static String fragment(String html, String name) {
        Matcher start = Pattern.compile("<th:block th:fragment=\"" + Pattern.quote(name) + "\">").matcher(html);
        assertThat(start.find()).as(name).isTrue();
        return html.substring(start.end(), html.indexOf("</th:block>\n\n", start.end()) < 0 ? html.length() : html.indexOf("</th:block>\n\n", start.end()));
    }

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(RES.resolve(path)), StandardCharsets.UTF_8);
    }
}
