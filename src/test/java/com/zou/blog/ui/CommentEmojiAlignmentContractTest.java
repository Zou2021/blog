package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommentEmojiAlignmentContractTest {

    @Test
    void guestbookKeepsInlineEmojiVerticallyCentered() throws IOException {
        String template = readResource("templates/themes/pinghsu/links.html");
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(template.contains("vertical-align: middle !important;"));
        assertTrue(template.contains("vertical-align: middle;"));
        assertFalse(template.contains("vertical-align: text-bottom"));
        assertFalse(stylesheet.contains("--comment-emoji-baseline"));
        assertFalse(readResource("static/css/comment-emoji-optical.css").contains("translateY("));
        assertTrue(stylesheet.contains("padding: 14px !important;"));
    }

    @Test
    void articleCommentsKeepInlineEmojiVerticallyCentered() throws IOException {
        String template = readResource("templates/themes/pinghsu/post.html");
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(template.contains("vertical-align: middle !important;"));
        assertFalse(template.contains("vertical-align: text-bottom"));
        assertFalse(stylesheet.contains("--comment-emoji-baseline"));
        assertTrue(readResource("static/css/comment-emoji-optical.css").contains("--comment-text-midpoint"));
        assertTrue(stylesheet.contains("padding: 14px !important;"));
    }

    private String readResource(String path) throws IOException {
        if (path.startsWith("templates/")) return TemplateResources.read(path);
        InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new IOException("测试资源不存在: " + path);
        }

        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
