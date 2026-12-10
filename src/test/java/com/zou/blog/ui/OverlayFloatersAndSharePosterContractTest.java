package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-03 一轮：弹层打开时悬浮按钮（返回顶部、音乐气泡）要淡出、关掉后淡回来；流萤明暗按钮的图标；留言「回复」按钮的状态；
 * 分享海报和分享弹窗重做。锁住修法，别被改回去。
 */
class OverlayFloatersAndSharePosterContractTest {

    @Test
    void backToTopTreatsEveryOverlayAsOpenByItsStateNotItsHalfFadedOpacity() throws IOException {
        String footer = TemplateResources.read("static/js/back-to-top.js");
        // 回复弹窗、AI 助手、各主题手机抽屉、首页小程序码、搜索、表情包底部抽屉：打开时都是从透明淡入，看透明度会漏判
        assertThat(footer).contains("var OPEN_BY_STATE = [", "'.reply-modal',", "'#aiChatWindow.active',", "'.nav-scrim.is-open',",
                "'#pc-drawer-backdrop.is-open',", "'#home-mini-program-dialog.is-open',", "'#shareImageModal[aria-hidden=\"false\"]',",
                "'.comment-sticker-backdrop:not([hidden])'");
        // 关的时候是淡出：这些不再交给看透明度的通用检查（半路查到还没淡完会一直当成开着，返回顶部回不来）
        assertThat(footer).contains("return !element.matches(STATE_HOSTS) && isElementVisible(element);",
                "function recheckAfterTransition()", "attributeFilter: ['class', 'style', 'open', 'aria-hidden', 'hidden'],");
        // 箴言页没有这套脚本，自己打标记
        String proverbs = TemplateResources.read("templates/themes/pinghsu/proverbs.html");
        assertThat(proverbs).contains("document.body.classList.add('air-modal-open');", "document.body.classList.remove('air-modal-open');");
    }

    @Test
    void musicBubbleFadesOutUnderOverlaysLikeTheBackToTopButton() throws IOException {
        String music = TemplateResources.read("static/css/blog-music-player.css");
        assertThat(music).contains("transition: opacity .2s ease, visibility 0s linear 0s;",
                "body.air-modal-open .blog-music {", "transition: opacity .2s ease, visibility 0s linear .2s;");
    }

    @Test
    void fireflyDrawerLocksOnlyTheBodySoTheScrollPositionSurvives() throws IOException {
        String css = TemplateResources.read("static/css/themes/firefly/theme.css");
        assertThat(css).contains("body.ff-menu-open { overflow: hidden; }").doesNotContain("html:has(body.ff-menu-open)");
    }


    @Test
    void fireflyThemeButtonShowsWhereItWillSwitchTo() throws IOException {
        String header = TemplateResources.read("templates/themes/firefly/header.html");
        // 白天显示月亮（.ff-icon-light 是「白天时显示」），黑夜显示太阳；不再用 FA4 的 fa-sun-o / fa-moon-o
        assertThat(header).contains("<svg class=\"ff-svg ff-icon-light\" viewBox=\"0 0 24 24\" aria-hidden=\"true\"><path d=\"M12 21q-3.775",
                "<svg class=\"ff-svg ff-icon-dark\" viewBox=\"0 0 24 24\" aria-hidden=\"true\"><path d=\"M11 3V2")
                .doesNotContain("fa fa-sun-o ff-icon-light");
        assertThat(TemplateResources.read("static/css/themes/firefly/theme.css"))
                .contains(".ff-icon-dark { display: none; }", ":root[data-blog-theme=\"dark\"] .ff-icon-light { display: none; }");
    }

    @Test
    void replyButtonKeepsItsRestingLookWhenHoveredFocusedOrPressed() throws IOException {
        // 用户在流萤里提的（点完还是绿的、悬停样式叠在一起），另外五套主题实测同样有，一起锁
        for (String[] theme : new String[][]{{"firefly", "ff"}, {"galaxy", "gx"}, {"bento", "bt"}, {"pictorial", "pc"}, {"paper", "pp"}}) {
            String css = TemplateResources.read("static/css/themes/" + theme[0] + "/theme.css");
            String button = "." + theme[1] + "-page .comment .actions .reply .ui.basic.teal.button";
            assertThat(css).as(theme[0]).contains(button + ":focus,", button + ":active {", button + "::before { display: none !important; }")
                    .doesNotContain("." + theme[1] + "-page .reply .ui.button:hover, ." + theme[1] + "-page .toggle-replies-btn:hover");
        }
        // 指针状态继承静止样式；不再为点击、悬停重复声明另一套配色。
        assertThat(TemplateResources.read("static/css/airjournal.css"))
                .contains(".airjournal-article .reply .ui.button", ".airjournal-about .reply .ui.button");
        assertThat(TemplateResources.read("static/css/semantic-subset.css"))
                .doesNotContain(".ui.basic.teal.button:focus{", ".ui.basic.teal.button:active{");
    }

    @Test
    void posterBreaksLinesByWordsAndDrawsCoverAndAvatarWithoutTaintingTheCanvas() throws IOException {
        String share = TemplateResources.read("static/js/article-share.js");
        // 英文单词、数字整体换行（@RestController、#tag、Mybatis‑Plus 的不断行连字符也算在词里），标点不放行首
        assertThat(share).contains("function breakPosterLines(ctx, text, maxWidth, maxLines)",
                ".match(/[A-Za-z0-9@#][A-Za-z0-9_\\-\\u2010\\u2011.\\/+#%'@&]*| |[\\s\\S]/g)", "var POSTER_NO_LINE_START = ")
                .doesNotContain("function calculateTextLines", "text.split('')");
        // 开括号跟着后面的词走；整行一个「(长词)」时让后面那个标点挂在行尾，不为它拆词，也不留下单独一个「(」或让「）」打头；
        // 一行放不下的长词才拆，尽量在 / . 后面断
        assertThat(share).contains("while (start > 0 && POSTER_NO_LINE_END.indexOf(line.charAt(start - 1)) >= 0) start--;",
                "var soft = Math.max(token.lastIndexOf('/', take - 1), token.lastIndexOf('.', take - 1));")
                .doesNotContain("var split = Math.max(head.lastIndexOf('/', cut - 2)");
        // 封面、头像带跨域请求取（同一张只下一次，指针移到分享按钮上就开始下），每次生成最多等 6 秒，没等到走渐变底 / 字头像；二维码按导出像素画
        assertThat(share).contains("image.crossOrigin = 'anonymous';", "}, 6000);", "?imageMogr2/thumbnail/640x/quality/80/format/jpg/ignore-error/1",
                "button.addEventListener(type, prefetchPosterImages, {passive: true});",
                "width: qr.size * pixelRatio,", "function drawPosterCoverFallback(ctx, box)", "if (generation !== posterGeneration) return null;");
        assertThat(share).contains("function showPosterImage(canvas) {\n        // 生成期间弹窗被关掉又打开过：旧的这次交出 null，等新的那次\n        if (!canvas) return;");
    }

    @Test
    void shareDialogCarriesPosterDataAndNoExplanatoryCopy() throws IOException {
        String article = TemplateResources.read("templates/components/article.html");
        String dialog = article.substring(article.indexOf("<th:block th:fragment=\"shareModal\">"),
                article.indexOf("<th:block th:fragment=\"customAlert\">"));
        assertThat(dialog).contains("data-cover=${article.articleThumbnail},data-category=${article.categorysName},data-tags=${article.tagsName}",
                "data-read-time=${readTime}")
                .doesNotContain("生成分享海报，或复制链接发送给朋友", "把好内容分享给朋友", "二维码已放入海报", "share-image-side");
        // 云笺的弹窗是自己的一份标记，同样带上海报数据（尺寸、版式的契约在 ShareCardContractTest）
        assertThat(TemplateResources.read("templates/themes/pinghsu/post.html"))
                .contains("th:attr=\"data-cover=${article.articleThumbnail},data-category=${article.categorysName}");
    }
}
