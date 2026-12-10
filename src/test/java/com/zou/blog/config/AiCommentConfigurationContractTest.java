package com.zou.blog.config;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiCommentConfigurationContractTest {

    @Test
    void auditAndReplyUseOneZhiLunaConfiguration() throws IOException {
        String yaml = readResource("blog.yml").replace("\r\n", "\n");
        int commentStart = yaml.indexOf("  comment:\n");
        int commentEnd = yaml.indexOf("\n# 接口盒子", commentStart);
        assertTrue(commentStart >= 0);
        assertTrue(commentEnd > commentStart);

        String commentConfig = yaml.substring(commentStart, commentEnd);
        assertTrue(commentConfig.contains(
                "api-key: \"${ZHI_API_KEY:"));
        assertTrue(commentConfig.contains(
                "base-url: \"${ZHI_API_URL:https://zhi-api.com/v1}\""));
        assertTrue(commentConfig.contains("model: \"gpt-6-luna\""));
        assertFalse(commentConfig.contains("text-api-key:"));
        assertFalse(commentConfig.contains("text-fallback-api-key:"));
        assertFalse(commentConfig.contains("image-api-key:"));
        assertFalse(commentConfig.contains("ChatAnywhere"));
        assertFalse(commentConfig.contains("Moonshot"));
    }

    private String readResource(String path) throws IOException {
        InputStream input = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream(path);
        if (input == null) {
            throw new IOException("Missing test resource: " + path);
        }
        try (InputStream stream = input;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
