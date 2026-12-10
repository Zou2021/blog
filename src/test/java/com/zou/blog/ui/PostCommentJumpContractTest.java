package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PostCommentJumpContractTest {

    @Test
    void postHeaderCommentCountLinksToTheCommentForm() throws IOException {
        String template = readResource("templates/themes/pinghsu/post.html");

        assertTrue(template.contains("class=\"post-data-item post-comment-jump\" href=\"#comment-form\""));
        assertTrue(template.contains("aria-label=\"跳转到评论区\""));
        assertTrue(template.contains("id=\"comment-form\""));
    }

    @Test
    void jumpTargetAccountsForTheFixedHeaderAndKeyboardFocus() throws IOException {
        String template = readResource("templates/themes/pinghsu/post.html");

        assertTrue(template.contains("body.airjournal-article #comment-form"));
        assertTrue(template.contains("scroll-margin-top: 96px"));
        assertTrue(template.contains(".post-comment-jump:focus-visible"));
        assertTrue(template.contains("outline: 2px solid var(--air-primary)"));
    }

    private String readResource(String path) throws IOException {
        if (path.startsWith("templates/")) return TemplateResources.read(path);
        InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new IOException("Missing test resource: " + path);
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
