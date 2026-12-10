package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-06：正文与留言里的七牛图片在页面上照旧是缩略图（QiniuImageUrl），只有点开大图时才按需取原图；
 * 先显示已加载的缩略图，原图在后台下载并 decode() 完再换上（不闪白、不卡），加载超过 400ms 显示转圈，关掉或翻页作废。
 * 文章页和留言板（六套主题）共用 comment-lightbox.js（2026-10-08 前是 pinghsu-post-2.js、pinghsu-links-6.js 两份拷贝）。
 */
class LightboxOriginalImageContractTest {

    @Test
    void bothLightboxesLoadTheOriginalOnlyWhenOpened() throws IOException {
        for (String script : new String[]{"static/js/comment-lightbox.js"}) {
            String js = TemplateResources.read(script);
            assertThat(js).as(script).contains(
                    "const ORIGINAL_IMAGE_HOSTS = ['media.example.com', 'assets.example.com'];",
                    "return parsed.origin + parsed.pathname;",
                    "const ready = loader.decode ? loader.decode().catch(function () {}) : Promise.resolve();",
                    "if (token !== lightboxState.originalLoadToken) return;",
                    "loadingTimer = setTimeout(function () { el.classList.add('is-visible'); }, 400);",
                    "function cancelOriginalLoad() {",
                    "showInLightbox(");
        }
        // 页面上的图仍是缩略图：渲染端的处理参数不动
        assertThat(new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                "src/main/java/com/zou/blog/util/QiniuImageUrl.java")), java.nio.charset.StandardCharsets.UTF_8))
                .contains("\"?imageMogr2/thumbnail/1080x/quality/78/format/webp/ignore-error/1\"");
    }

    /** 2026-10-06：评论 / 留言里点开的图只在那一楼（楼主 + 全部回复）里左右翻，正文的图只在正文里翻；系统表情不进翻页，表情包和照片进。 */
    @Test
    void navigationStaysInsideOneFloorAndSkipsSystemEmoji() throws IOException {
        for (String script : new String[]{"static/js/comment-lightbox.js"}) {
            String js = TemplateResources.read(script);
            assertThat(js).as(script).contains(
                    "function previewScopeOf(img) {",
                    "const article = img.closest('#article-content');",
                    "while (floor && floor.parentElement && floor.parentElement.closest('.comment')) {",
                    "Array.from(scope.querySelectorAll('img'))",
                    "img.getClientRects().length > 0")
                    .doesNotContain("Array.from(mainContent.querySelectorAll('img'))");
        }
        assertThat(TemplateResources.read("static/js/comment-lightbox.js"))
                .contains("!shouldIgnorePreviewImage(img) &&", "img.src.includes(emojiPathPrefix);");
    }
}
