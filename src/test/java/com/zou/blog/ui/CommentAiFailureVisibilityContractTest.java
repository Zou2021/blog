package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommentAiFailureVisibilityContractTest {

    @Test
    void publicCommentPagesUseOnlyTheGenericAiUnavailableMessage() throws IOException {
        for (String templateName : new String[]{"post.html", "links.html"}) {
            String template = readResource(
                    "templates/themes/pinghsu/" + templateName);

            assertTrue(template.contains(
                    "当前AI服务暂时不可用，请稍后再试。"), templateName);
            assertTrue(template.contains("'AI服务暂不可用'"), templateName);
            assertFalse(template.contains(
                    "自动回复生成失败，未取得具体错误信息"), templateName);
            assertFalse(template.contains(
                    "'审核失败', title + '\\n原因：'"), templateName);
        }
    }

    @Test
    void adminControllerStillLoadsTheStoredDiagnosticReason() throws IOException {
        String controller = readSource(
                "com/zou/blog/web/controller/admin/CommentsController.java");

        assertTrue(controller.contains("comment.setAuditReason("));
        assertTrue(controller.contains(
                "CommentAuditStatusCodec.extractReason(comment.getIp())"));
    }

    @Test
    void adminFailureReasonDoesNotRenderInlineInTheDesktopStatusColumn()
            throws IOException {
        String template = readResource("templates/admin/admin_comments.html");

        assertFalse(template.contains("class=\"audit-status-reason\""));
        assertFalse(template.contains("desktop-audit-reason"));
        assertTrue(template.contains(
                "class=\"audit-reason-details mobile-audit-reason\""));
        assertTrue(template.contains("<summary>查看失败原因</summary>"));
        assertTrue(template.contains("th:title=\"${comment.auditReason}\""));
        assertTrue(template.contains(
                "class=\"audit-reason-content\" th:text=\"${comment.auditReason}\""));
    }

    private String readResource(String path) throws IOException {
        if (path.startsWith("templates/")) return TemplateResources.read(path);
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

    private String readSource(String path) throws IOException {
        java.nio.file.Path source = java.nio.file.Paths.get("src/main/java")
                .resolve(path);
        return new String(
                java.nio.file.Files.readAllBytes(source),
                StandardCharsets.UTF_8);
    }
}
