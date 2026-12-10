package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArticleAssistantFullContextContractTest {

    @Test
    void browserSendsOnlyTheArticleIdentityQuestionAndHistory() throws IOException {
        String template = readResource("templates/themes/pinghsu/post.html");

        assertTrue(template.contains("articleId: articleId"));
        assertTrue(template.contains("question: question"));
        assertTrue(template.contains("history: messages.slice(0, -1).slice(-10)"));
        assertFalse(template.contains("articleContent: articleContent"));
        assertFalse(template.contains("articleTitle: articleTitle"));
        assertFalse(template.contains("function extractArticleContent()"));
        assertFalse(template.contains("articleContent.substring(0, 8000)"));
    }

    @Test
    void backendDoesNotTrustOrTruncateClientArticleContent() throws IOException {
        String controller = readResourceText("com/zou/blog/web/controller/front/ArticleAiChatController.java");
        String service = readResourceText("com/zou/blog/service/impl/AiChatServiceImpl.java");

        assertFalse(controller.contains("requestBody.get(\"articleContent\")"));
        assertFalse(controller.contains("MAX_AI_CONTENT_CHARS"));
        assertTrue(controller.contains("articleAiTasks.submit(articleId, question, history,"));
        String tasks = readResourceText("com/zou/blog/service/ArticleAiTaskService.java");
        assertTrue(tasks.contains("ai.answer(task.getArticleId()"));
        assertFalse(tasks.contains("articleContent"));
        assertFalse(service.contains("MAX_CONTENT_LENGTH"));
        assertFalse(service.contains("truncateContent"));
        assertTrue(service.contains("articleAiContextService.load(articleId)"));
        assertTrue(service.contains("完整文章资料"));
    }

    @Test
    void articleIdLookupReturnsTheCompleteArticleRecordNeededByTheAssistant() throws IOException {
        String mapper = readResource("mapper-blog/custom/ArticleMapperCustom.xml");
        int queryStart = mapper.indexOf("<select id=\"findByArticleId\"");
        int queryEnd = mapper.indexOf("</select>", queryStart);
        String query = mapper.substring(queryStart, queryEnd);

        assertTrue(query.contains("a.*"));
        assertTrue(query.contains("GROUP BY a.id"));
        assertTrue(query.contains("AS categorys"));
        assertTrue(query.contains("AS tags"));
    }

    @Test
    void assistantCodeTextDoesNotRenderASecondBackgroundLayer() throws IOException {
        String template = readResource("templates/themes/pinghsu/post.html");

        assertTrue(template.contains("AI code uses the card body as its only surface"));
        assertTrue(template.contains(".ai-chat-message-content .code-body pre code.hljs"));
        assertTrue(template.contains(".ai-chat-message-content.markdown-body .code-body pre code.hljs"));
        assertTrue(template.contains("background: transparent !important;"));
        assertTrue(template.contains("box-shadow: none !important;"));
    }

    private String readResource(String path) throws IOException {
        if (path.startsWith("templates/")) return TemplateResources.read(path);
        InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new IOException("Missing test resource: " + path);
        }
        return read(input);
    }

    private String readResourceText(String sourcePath) throws IOException {
        java.nio.file.Path source = java.nio.file.Paths.get("src/main/java").resolve(sourcePath);
        return new String(java.nio.file.Files.readAllBytes(source), StandardCharsets.UTF_8);
    }

    private String read(InputStream input) throws IOException {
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
