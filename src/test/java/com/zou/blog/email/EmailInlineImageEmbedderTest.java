package com.zou.blog.email;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.MimeMessageHelper;

import javax.mail.Session;
import javax.mail.internet.MimeMessage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmailInlineImageEmbedderTest {

    private static final byte[] JPEG = jpeg(2000);
    private static final String PHOTO =
            "https://media.example.com/comment-img/a.jpg?imageMogr2/thumbnail/1080x/quality/78/format/webp/ignore-error/1";

    @Test
    void replacesImageHostPicturesWithCidAndFetchesEmailSizedJpeg() {
        List<String> fetched = new ArrayList<>();
        EmailInlineImageEmbedder embedder = new EmailInlineImageEmbedder(url -> {
            fetched.add(url);
            return JPEG;
        });

        EmailInlineImageEmbedder.Result result = embedder.embed(
                "<p>看图</p><img src=\"" + PHOTO + "\" alt=\"评论图片\">"
                        + "<img src=\"" + PHOTO + "\">"
                        + "<img src=\"https://assets.example.com/files/b.png\">");

        assertEquals(2, result.getImages().size());
        assertEquals(2, fetched.size());
        assertEquals("https://media.example.com/comment-img/a.jpg"
                + "?imageMogr2/thumbnail/720x%3E/format/jpg/quality/80", fetched.get(0));
        assertEquals("https://assets.example.com/files/b.png"
                + "?imageMogr2/thumbnail/720x%3E/format/jpg/quality/80", fetched.get(1));
        assertFalse(result.getHtml().contains("https://media.example.com"));
        assertFalse(result.getHtml().contains("https://assets.example.com"));
        String cid = result.getImages().get(0).getContentId();
        assertEquals(2, count(result.getHtml(), "src=\"cid:" + cid + "\""), "同一张图只附一次");
        assertEquals("image/jpeg", result.getImages().get(0).getContentType());
    }

    @Test
    void keepsOriginalLinkWhenDownloadFailsOrIsNotAnImage() {
        EmailInlineImageEmbedder embedder = new EmailInlineImageEmbedder(url -> {
            if (url.contains("broken")) {
                throw new IOException("HTTP 400");
            }
            return "{\"error\":\"x\"}".getBytes(StandardCharsets.UTF_8);
        });
        String html = "<img src=\"https://media.example.com/other/broken.jpg\">"
                + "<img src=\"https://media.example.com/other/json.jpg\">";

        EmailInlineImageEmbedder.Result result = embedder.embed(html);

        assertTrue(result.getImages().isEmpty());
        assertEquals(html, result.getHtml());
    }

    @Test
    void leavesForeignImagesAndPlainHtmlUntouched() {
        EmailInlineImageEmbedder embedder = new EmailInlineImageEmbedder(url -> {
            throw new AssertionError("不应下载 " + url);
        });
        String html = "<img src=\"https://www.dogetu.com/data/doutula/abc.gif\">"
                + "<img src=\"http://localhost:8091/static/img/emoji/smile.png\">";

        assertEquals(html, embedder.embed(html).getHtml());
        assertSame(null, embedder.embed(null).getHtml());
    }

    @Test
    void capsTheNumberOfEmbeddedImages() {
        EmailInlineImageEmbedder embedder = new EmailInlineImageEmbedder(url -> JPEG);
        StringBuilder html = new StringBuilder();
        for (int i = 0; i < EmailInlineImageEmbedder.MAX_IMAGES + 2; i++) {
            html.append("<img src=\"https://media.example.com/img/").append(i).append(".jpg\">");
        }

        EmailInlineImageEmbedder.Result result = embedder.embed(html.toString());

        assertEquals(EmailInlineImageEmbedder.MAX_IMAGES, result.getImages().size());
        assertEquals(2, count(result.getHtml(), "src=\"https://media.example.com/img/"));
    }

    @Test
    void gifKeepsOriginalFileSoAnimationSurvives() {
        assertEquals("https://media.example.com/img/a.GIF",
                EmailInlineImageEmbedder.emailVariant("https://media.example.com/img/a.GIF?x=1"));
    }

    @Test
    void producesRelatedMultipartThatMailClientsRenderInline() throws Exception {
        EmailInlineImageEmbedder.Result body = new EmailInlineImageEmbedder(url -> JPEG)
                .embed("<img src=\"" + PHOTO + "\">");
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setTo("someone@example.com");
        helper.setSubject("t");
        helper.setText(body.getHtml(), true);
        for (EmailInlineImageEmbedder.InlineImage image : body.getImages()) {
            helper.addInline(image.getContentId(), new ByteArrayResource(image.getBytes()), image.getContentType());
        }
        message.saveChanges();

        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        message.writeTo(raw);
        String mime = raw.toString("ISO-8859-1");
        assertTrue(mime.contains("multipart/related"), mime);
        assertTrue(mime.contains("Content-ID: <comment-img-1@example.com>"), mime);
        assertTrue(mime.contains("Content-Type: image/jpeg"), mime);
        assertTrue(mime.contains("Content-Disposition: inline"), mime);
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
    }

    private static byte[] jpeg(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        return bytes;
    }
}
