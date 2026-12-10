package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-02 流萤第四轮（线上 Lighthouse 体检）锁住的几处：留言板白下的图片、封面多档尺寸、几个无障碍问题。
 */
class PageWeightAndA11yContractTest {

    @Test
    void danmakuParsesCommentHtmlWithoutDownloadingItsImages() throws IOException {
        // 弹幕接口一次给 400 多条留言；塞进普通 div 的 innerHTML 会立刻下载里面每张图（实测 3.4 MB 表情包 + 2.7 MB 照片），弹幕里却只显示「分享了一张图片」
        String wall = TemplateResources.read("static/js/guestbook-danmaku.js");
        assertThat(wall).contains("var holder = document.createElement('template');",
                "return parseMessageContent(holder.content || holder);");
        // 弹幕的名称取弹幕上的字，不再每条都叫「查看这条留言」
        assertThat(wall).doesNotContain("node.setAttribute('aria-label', getDanmakuLabel('itemLabel'));");
    }

    @Test
    void emojiPanelsLoadTheirImagesOnlyWhenOpened() throws IOException {
        String links = TemplateResources.read("static/js/comment-main-editor.js");
        assertThat(links).contains("let emojiLoaded = false;", "if (!emojiLoaded) {",
                "<img src=\"${emojiPathPrefix}${file}.png\" alt=\"${file}\" loading=\"lazy\">");
        assertThat(links).doesNotContain("// 初始化\n        generateEmojiPanel();");
        // 回复弹窗（文章页、留言板共用 comment-core.js）
        assertThat(TemplateResources.read("static/js/comment-core.js")).contains("alt=\"${file}\" loading=\"lazy\"");
    }

    @Test
    void postCardCoversOfferSmallerWidthsForDesktopScreens() throws IOException {
        for (String page : new String[]{"templates/themes/firefly/index.html", "templates/themes/firefly/page-category.html"}) {
            assertThat(TemplateResources.read(page)).as(page)
                    .contains("th:srcset=\"${commons.coverSrcset(article.articleThumbnail)}\" sizes=\"(max-width: 767px) calc(100vw - 24px), (max-width: 1023px) 354px, (max-width: 1279px) calc((100vw - 352px) / 2), 464px\"");
        }
        // sizes 依据：手机左右各 12px；平板两列；宽屏扣除侧栏、栅格间距，卡片最宽 464px。
        String css = TemplateResources.read("static/css/themes/firefly/theme.css");
        assertThat(css).contains(".ff-grid, .ff-grid-post { padding: 0 max(12px, env(safe-area-inset-right)) 0 max(12px, env(safe-area-inset-left)); gap: 14px; }", ".ff-post-grid { grid-template-columns: minmax(0, 1fr); gap: 12px; }");
    }


    @Test
    void disabledPagerButtonsAreNotLinks() throws IOException {
        for (String page : new String[]{"templates/themes/firefly/index.html", "templates/themes/firefly/page-category.html"}) {
            assertThat(TemplateResources.read(page)).as(page).contains(
                    "<span th:unless=\"${current > 1}\" class=\"item arrow disabled\" role=\"link\" aria-disabled=\"true\" aria-label=\"上一页\">",
                    "<span th:unless=\"${current < total}\" class=\"item arrow disabled\" role=\"link\" aria-disabled=\"true\" aria-label=\"下一页\">",
                    "<a th:if=\"${current > 1}\" class=\"item arrow\" th:href=",
                    "<a th:if=\"${current < total}\" class=\"item arrow\" th:href=");
        }
    }

    @Test
    void editorsAreTextboxesAndCodeToggleIsKeyboardReachable() throws IOException {
        for (String page : new String[]{"templates/components/comments.html", "templates/themes/pinghsu/post.html", "templates/themes/pinghsu/links.html"}) {
            assertThat(TemplateResources.read(page)).as(page)
                    .contains("<div id=\"comment-editable\" contenteditable=\"true\" class=\"comment-input-div\" role=\"textbox\" aria-multiline=\"true\"")
                    .contains("aria-label=\"留言内容\"");
        }
        assertThat(TemplateResources.read("static/js/comment-core.js"))
                .contains("<div id=\"reply-editable\" contenteditable=\"true\" role=\"textbox\" aria-multiline=\"true\" aria-label=\"回复内容\"");
        String code = TemplateResources.read("static/js/article-code-blocks.js");
        assertThat(code).contains("expandBtn.tabIndex = 0;", "if (e.key === 'Enter' || e.key === ' ') {")
                .doesNotContain("expandBtn.setAttribute('aria-label', '展开代码');");
    }

    @Test
    void sidebarLinksAreNamedByTheirVisibleText() throws IOException {
        // 「我的入口」的 aria-label 只取了标题，显示的是「标题 + 简介」，读屏名称和看到的字对不上
        String guestbook = TemplateResources.read("templates/components/guestbook.html");
        String links = guestbook.substring(guestbook.indexOf("<ul class=\"personal-links\">"), guestbook.indexOf("</ul>", guestbook.indexOf("<ul class=\"personal-links\">")));
        assertThat(links).contains("<li><a href=\"https://ai.example.invalid\"><i class=\"fa fa-bolt\" aria-hidden=\"true\"></i><span>通意千应</span>")
                .doesNotContain("aria-label=");
    }

    @Test
    void sidebarWidgetTitlesFollowThePageHeading() throws IOException {
        // 页面只有一个 h1（首屏标题），文章卡片标题是 h2；侧栏标题原来是 h3，从 h1 直接跳到 h3
        assertThat(TemplateResources.read("templates/themes/firefly/header.html"))
                .contains("<h2 class=\"ff-widget-title\">").doesNotContain("<h3 class=\"ff-widget-title\">");
        // 留言页自己的卡片标题（10-02 起「朋友们」挪进左栏，其余删掉）同样不能退回 h3
        assertThat(TemplateResources.read("templates/themes/firefly/links.html")).doesNotContain("<h3 class=\"ff-widget-title\">");
    }

    @Test
    void fireflyPreloadsTheIconFontAtTheExactUrlTheStylesheetUses() throws IOException {
        // 样式表在 /css/ 下，里面写的是相对地址 ../fonts/…，浏览器解析成 /fonts/…（线上返回的样式表也已改写成这个绝对地址）
        Matcher fa4 = Pattern.compile("url\\(\\.\\./(fonts/fontawesome/fa4\\.woff2\\?v=[^)]+)\\)")
                .matcher(TemplateResources.read("static/css/fontawesome-subset.css"));
        assertThat(fa4.find()).isTrue();
        // 地址差一个字符就会下两遍（预加载一份、样式表再要一份）
        assertThat(TemplateResources.read("templates/components/head.html"))
                .contains("<link rel=\"preload\" th:if=\"${blogTheme == 'firefly' or blogTheme == 'journal'}\" href=\"/" + fa4.group(1) + "\" as=\"font\" type=\"font/woff2\" crossorigin=\"anonymous\">");
    }

    @Test
    void musicCoverIsRequestedAtTheSizeItIsShown() throws IOException {
        String player = TemplateResources.read("static/js/blog-music-player.js");
        assertThat(player).contains("var COVER_SIZE = (window.devicePixelRatio || 1) > 2 ? 160 : ((window.devicePixelRatio || 1) > 1 ? 120 : 60);",
                "coverUrl(track.cover, COVER_SIZE)) + '\" alt=\"\" width=\"52\" height=\"52\">'");
    }

    @Test
    void sharePosterIsDrawnAfterTheDialogPaints() throws IOException {
        String share = TemplateResources.read("static/js/article-share.js");
        int open = share.indexOf("modal.style.display = 'flex';");
        int frame = share.indexOf("window.requestAnimationFrame(function () {", open);
        int draw = share.indexOf("generateShareImage().then(showPosterImage)", open);
        assertThat(open).isPositive();
        assertThat(frame).isGreaterThan(open).isLessThan(draw);
    }

    @Test
    void errorPagesAllowZoomAndOfferAWayHome() throws IOException {
        for (String page : new String[]{"templates/error/404.html", "templates/error/500.html"}) {
            assertThat(TemplateResources.read(page) + TemplateResources.read("templates/error/layout.html")).as(page)
                    .contains("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">")
                    .doesNotContain("user-scalable=0");
        }
        assertThat(TemplateResources.read("templates/error/layout.html")).contains("<a href=\"/\">回到首页</a>");
    }
}
