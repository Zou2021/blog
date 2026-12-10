package com.zou.blog.email;

import com.zou.blog.util.CommentContentHtml;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BlogEmailTemplateRendererTest {

    private static final String PHOTO = "https://media.example.com/comment-img/202610/photo.jpg";
    private static final String URL = "http://localhost:8091/links?commentId=12&threadId=10";

    @Test
    void everyNotificationKeepsPhotosInsideTheSameResponsiveShell() {
        String content = CommentContentHtml.sanitizeSubmission("横图与长图\n<img src=\"" + PHOTO
                + "\" alt=\"评论图片\"><img src=\"" + PHOTO + "\" alt=\"第二张图片\">");
        List<String> notifications = Arrays.asList(
                BlogEmailTemplateRenderer.renderNewComment("博主", "留言板", content, URL),
                BlogEmailTemplateRenderer.renderNotification("读者", "留言板", content, URL),
                BlogEmailTemplateRenderer.renderAuditApprovedFallback("读者", "留言板", content, URL),
                BlogEmailTemplateRenderer.renderApprovedAndReplied("读者", "留言板", content, "已收到，谢谢！", URL),
                BlogEmailTemplateRenderer.renderAuditFailedForBlogger("读者", "留言板", content, "审核暂时不可用", URL));
        for (String html : notifications) {
            Document document = Jsoup.parse(html);
            assertThat(document.select(".email-container")).hasSize(1);
            assertThat(document.select(".email-header").text()).contains("Mayday · 博客通知");
            assertThat(document.select(".email-footer").text()).contains("此邮件由系统自动发送");
            assertThat(document.select(".cta-button").attr("href")).isEqualTo(URL);
            assertThat(document.select(".email-container img.email-photo")).hasSize(2);
            assertThat(document.select(".email-container").attr("width")).isEqualTo("100%");
            for (Element table : document.select("table")) {
                assertThat(table.attr("style")).contains("table-layout:fixed");
            }
            for (Element image : document.select("img")) {
                assertThat(image.attr("style")).contains("width:100%", "height:auto")
                        .doesNotContain("width: auto", "width:auto");
                assertThat(image.attr("width")).isEqualTo("480");
                assertThat(image.hasAttr("srcset")).isFalse();
            }
        }
    }

    @Test
    void uploadedPhotoFormattingDoesNotChangeTheWebRendering() {
        String stored = CommentContentHtml.sanitizeSubmission("照片\n<img src=\"" + PHOTO + "\">");
        assertThat(CommentContentHtml.normalizeStoredHtml(stored))
                .contains("width: auto", "srcset=");
        assertThat(CommentContentHtml.normalizeForEmail(stored))
                .contains("width:100%", "width=\"480\"")
                .doesNotContain("srcset=", "width: auto");
    }

    @Test
    void emojiAndStickersKeepTheirOwnSizesAndRelativeSourcesBecomeAbsolute() {
        String html = CommentContentHtml.normalizeForEmail(
                "<img src=\"/static/img/emoji/smile.png\">"
                        + "<img src=\"https://www.dogetu.com/data/doutula/0123456789abcdef0123456789abcdef.gif\">"
                        + "<a href=\"/links\">留言板</a>");
        Document document = Jsoup.parseBodyFragment(html);
        assertThat(document.select("img").get(0).attr("src"))
                .isEqualTo("http://localhost:8091/static/img/emoji/smile.png");
        assertThat(document.select("img").get(0).attr("width")).isEqualTo("32");
        assertThat(document.select("img").get(0).attr("height")).isEqualTo("32");
        assertThat(document.select("img.email-sticker").attr("width")).isEqualTo("200");
        assertThat(document.select("a").attr("href")).isEqualTo("http://localhost:8091/links");
    }

    @Test
    void unbalancedCommentMarkupCannotSwallowTheButtonOrFooter() {
        String content = "<strong>未闭合的加粗<img src=\"" + PHOTO + "\">"
                + "<script>alert(1)</script><a href=\"javascript:alert(1)\">危险链接";
        Document document = Jsoup.parse(BlogEmailTemplateRenderer.renderNotification(
                "读者<script>", "留言板<img>", content, URL));
        assertThat(document.select("script,[onclick],[onerror],a[href^=javascript:]")).isEmpty();
        assertThat(document.select(".content-html strong")).hasSize(1);
        assertThat(document.select(".content-html .cta-button,.content-html .email-footer")).isEmpty();
        assertThat(document.select(".cta-button")).hasSize(1);
        assertThat(document.select(".email-footer")).hasSize(1);
        assertThat(document.select(".greeting").text()).contains("读者<script>");
    }

    @Test
    void securityCodeUsesTheSharedShellWithoutADeadActionLink() {
        Document document = Jsoup.parse(BlogEmailTemplateRenderer.renderImageDeleteCode("123456", 5));
        assertThat(document.select(".verification-code").text()).isEqualTo("123456");
        assertThat(document.select(".email-content").text()).contains("5 分钟内有效", "请勿转发");
        assertThat(document.select(".email-container").attr("data-email-theme"))
                .isEqualTo("blog-notification-v2");
        assertThat(document.select(".cta-button")).isEmpty();
        assertThat(document.select(".email-footer")).hasSize(1);
    }
}
