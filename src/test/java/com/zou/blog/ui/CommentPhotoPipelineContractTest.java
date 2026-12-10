package com.zou.blog.ui;

import com.zou.blog.service.CommentImageDataUrlResolver;
import com.zou.blog.util.CommentContentHtml;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 留言照片从前端标记到显示、审核的整条链路。
 *
 * <p>前端把照片序列化成 {@code <img src="https://media.example.com/comment-img/..." alt="评论图片">}
 * 追加在留言末尾；服务端要原样保留成块级图片、显示时补七牛缩略参数、AI 审核能取到这张图。</p>
 */
class CommentPhotoPipelineContractTest {

    private static final String PHOTO = "https://media.example.com/comment-img/202609/3f2c9a1e-0000-4000-8000-000000000001.jpg";

    @Test
    void serializedPhotoSurvivesSanitisingAndRendersAsABlockImage() {
        String submitted = "今天拍的\n<img src=\"" + PHOTO + "\" alt=\"评论图片\">";

        String stored = CommentContentHtml.sanitizeSubmission(submitted);
        String rendered = CommentContentHtml.normalizeStoredHtml(stored);

        assertThat(stored).contains(PHOTO);
        assertThat(rendered).contains("alt=\"评论图片\"").contains("display: block; max-width: 100%");
        assertThat(rendered).contains(PHOTO + "?imageMogr2/");
        // 网页上带 srcset 按屏幕挑小图；邮件不能带（图片会换成内嵌附件，HTML 里不能留图床地址）
        assertThat(rendered).contains(" 480w, ").contains("sizes=\"");
        assertThat(CommentContentHtml.normalizeForEmail(stored)).contains(PHOTO + "?imageMogr2/").doesNotContain("srcset");
        // 列表查询内外会各规范化一次：第二遍不能把 srcset 弄丢，也不能叠两份
        String twice = CommentContentHtml.normalizeStoredHtml(rendered);
        assertThat(twice).isEqualTo(rendered);
    }

    @Test
    void aiReviewSeesTheUploadedPhoto() {
        String stored = CommentContentHtml.sanitizeSubmission("<img src=\"" + PHOTO + "\" alt=\"评论图片\">");

        assertThat(CommentImageDataUrlResolver.extractTrustedImageUrls(stored, 5)).containsExactly(PHOTO);
    }

    @Test
    void everyComposerGetsTheUploaderThroughTheStickerPicker() throws IOException {
        for (String page : new String[]{"post", "links"}) {
            String html = TemplateResources.read("templates/themes/pinghsu/" + page + ".html");
            int photo = html.indexOf("<script th:src=\"@{/js/comment-photo-upload.js}\"></script>");
            int sticker = html.indexOf("<script th:src=\"@{/js/comment-sticker-picker.js}\"></script>");
            assertThat(photo).as(page).isPositive().isLessThan(sticker);
            assertThat(html).as(page).contains("<link rel=\"stylesheet\" th:href=\"@{/css/comment-photo.css}\">");
        }
        String picker = read("static/js/comment-sticker-picker.js");
        assertThat(picker).contains("window.CommentPhotoUpload.attach({")
                .contains("window.CommentPhotoUpload.markupFor(editor)")
                .contains("window.CommentPhotoUpload.destroy(state.photoState)")
                .contains("'<i class=\"far fa-face-laugh-squint\" aria-hidden=\"true\"></i>'");
        String uploader = read("static/js/comment-photo-upload.js");
        assertThat(uploader).contains("var UPLOAD_URL = '/api/comments/images';")
                .contains("var MAX_IMAGES = 4;")
                .contains("var MAX_EDGE = 1600;")
                .contains("input.accept = 'image/*';")
                .contains("'<img src=\"' + escapeAttribute(item.url) + '\" alt=\"评论图片\">'");
        // 主输入框（两页共用 comment-core.js）提交成功后要把照片一起清掉
        assertThat(read("static/js/comment-core.js")).contains("window.CommentPhotoUpload.clear(editable);");
    }

    /**
     * 2026-10-01 用户真机截图（流萤留言板的回复弹窗）：照片条贴着下面的工具栏、点开大图被弹窗盖住。
     */
    @Test
    void attachedPhotosSitInsideTheInputBoxAndOpenAboveTheReplyModal() throws IOException {
        // 照片条接进输入框：五套新主题主留言框、回复弹窗都要有底色、边框和内边距
        for (String theme : new String[]{"paper", "pictorial", "bento", "galaxy", "firefly"}) {
            assertThat(read("static/css/themes/" + theme + "/theme.css")).as(theme)
                    .contains("#comment-form .comment-photo-strip", "#reply-modal .comment-photo-strip", "padding: 10px 12px 12px !important;");
        }
        // 缩略图本身是可点的「查看大图」：不标成可点，手机浏览器会把手指吸到右上角的删除按钮上
        assertThat(read("static/js/comment-photo-upload.js"))
                .contains("image.setAttribute('role', 'button');", "image.setAttribute('aria-label', '查看大图');", "image.click();");
        // 留言板的大图要压过回复弹窗（9999、后插入 body）；附件缩略图只在自己那几张之间翻
        // 回复弹窗后插进 body，大图不是最后一个子节点就要挪到最后
        assertThat(read("static/js/comment-lightbox.js"))
                .contains("lightbox.style.zIndex = '2147483000';", "targetImage.closest('.comment-photo-strip')",
                        "lightbox.parentElement !== document.body || lightbox.nextElementSibling");
    }

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get("src/main/resources", path)), StandardCharsets.UTF_8);
    }
}
