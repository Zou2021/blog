package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-02 流萤第五轮：滚动时的主线程开销、键盘操作弹层、外站图片防盗链。
 */
class KeyboardAndRuntimeContractTest {

    @Test
    void danmakuStopsWhileTheFingerScrolls() throws IOException {
        // 页面出帧时每帧都要更新十几条正在飘的弹幕的样式：CPU 降速 4 倍的手机在留言板顶部滚动只剩 30 帧，停住后 60 帧
        String wall = TemplateResources.read("static/js/guestbook-danmaku.js");
        assertThat(wall).contains("setWallPaused(offscreen || scrolling);",
                "if (window.matchMedia && window.matchMedia('(pointer: coarse)').matches) {",
                "}, {passive: true, capture: true});");
        // 改用 WAAPI 直接给像素值实测反而更慢（每帧样式重算 7.4 → 15.5 ms），保持 CSS 动画
        assertThat(wall).doesNotContain("node.animate(");
    }

    @Test
    void replyDialogsWorkFromTheKeyboard() throws IOException {
        // 回复弹窗：文章页、留言板共用 comment-core.js
        for (String script : new String[]{"static/js/comment-core.js"}) {
            String source = TemplateResources.read(script);
            assertThat(source).as(script)
                    .contains("const openedByKeyboard = !!(replyEvent && replyEvent.type === 'click' && replyEvent.detail === 0);",
                            "$(document).on('keydown.replyModal', function (e) {",
                            "$(document).off('keydown.replyModal');",
                            "<button class=\"close-btn\" type=\"button\" aria-label=\"关闭\"",
                            "<span class=\"emoji-trigger\" role=\"button\" tabindex=\"0\" aria-label=\"插入表情\"",
                            "obj.querySelector('button')) || obj;");
        }
        for (String script : new String[]{"static/js/comment-main-editor.js"}) {
            assertThat(TemplateResources.read(script)).as(script)
                    .contains("if (e.key === 'Escape' && emojiPanel.classList.contains('active')) {");
        }
        // 分享弹窗：只有键盘打开才把焦点移进去，鼠标、触屏点开的焦点不动
        assertThat(TemplateResources.read("static/js/article-share.js"))
                .contains("var openedByKeyboard = !!(openEvent && openEvent.type === 'click' && openEvent.detail === 0);",
                        "if (openedByKeyboard && closeShareBtn) {", "shareReturnFocus.focus({preventScroll: true});");
    }

    @Test
    void scrollableRegionsAreReachableAndUniquelyNamed() throws IOException {
        assertThat(TemplateResources.read("static/js/article-code-blocks.js"))
                .contains("block.scrollsX = block.pre.scrollWidth > block.pre.clientWidth + 1;", "block.pre.tabIndex = 0;");
        assertThat(TemplateResources.read("static/js/blog-responsive.js"))
                .contains("wrapper.setAttribute(\"aria-label\", \"表格 \" + tableCount);")
                .doesNotContain("\"Scrollable table\"");
        // 目录组件自己就是 <aside aria-label="文章目录">，流萤右栏不能再套一层同名 aside
        String post = TemplateResources.read("templates/themes/firefly/post.html");
        assertThat(post).contains("<div class=\"ff-side ff-side-right ff-side-post\">").doesNotContain("<aside class=\"ff-side ff-side-right ff-side-post\"");
    }

    @Test
    void externalArticleImagesSkipTheReferrerAndTheLightboxFollows() throws IOException {
        String service = new String(Files.readAllBytes(Paths.get("src/main/java/com/zou/blog/service/impl/ArticleServiceImpl.java")), StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertThat(service).contains("QiniuImageUrl.externalImagesWithoutReferrer(\n                    QiniuImageUrl.rewriteImages(article.getArticleContent()))");
        assertThat(TemplateResources.read("static/js/comment-lightbox.js"))
                .contains("showInLightbox(targetImage);", "img.referrerPolicy = source.referrerPolicy || '';",
                        "loader.referrerPolicy = source.referrerPolicy || '';");
    }
}
