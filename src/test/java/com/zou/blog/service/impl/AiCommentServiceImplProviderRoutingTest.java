package com.zou.blog.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiCommentAuditResult;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.service.CommentImageDataUrlResolver;
import com.zou.blog.service.EmojiService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.net.SocketTimeoutException;
import java.util.Collections;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AiCommentServiceImplProviderRoutingTest {

    @Test
    void textAuditUsesPinnedZhiLunaRoute() {
        AiCommentProperties properties = properties();
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(restTemplate).build();

        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andExpect(header(HttpHeaders.AUTHORIZATION,
                        "Bearer zhi-comment-key"))
                .andExpect(content().string(
                        containsString("\"model\":\"gpt-6-luna\"")))
                .andExpect(content().string(
                        containsString("\"max_tokens\":200")))
                .andExpect(content().string(
                        containsString("\"temperature\":0.3")))
                .andRespond(withSuccess(auditResponse(true),
                        MediaType.APPLICATION_JSON));

        AiCommentServiceImpl target = service(
                properties, restTemplate, null);
        AiCommentAuditResult result = target.auditComment(
                comment("这是一条纯文字留言。"));

        assertTrue(result.isApproved());
        server.verify();
    }

    @Test
    void stickerAuditUsesTheSameZhiLunaRoute() {
        AiCommentProperties properties = properties();
        String stickerId = "0123456789abcdef0123456789abcdef";
        String imageUrl = "https://www.dogetu.com/dogetu/images/emo_d/"
                + stickerId + ".png";
        CommentImageDataUrlResolver resolver =
                mock(CommentImageDataUrlResolver.class);
        when(resolver.resolveAll(Collections.singletonList(imageUrl)))
                .thenReturn(Collections.singletonList(
                        "data:image/png;base64,SU1BR0U="));

        RestTemplate textRestTemplate = new RestTemplate();
        RestTemplate imageRestTemplate = new RestTemplate();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(imageRestTemplate).build();
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andExpect(header(HttpHeaders.AUTHORIZATION,
                        "Bearer zhi-comment-key"))
                .andExpect(content().string(
                        containsString("\"model\":\"gpt-6-luna\"")))
                .andExpect(content().string(
                        containsString("\"type\":\"image_url\"")))
                .andExpect(content().string(
                        containsString("\"max_tokens\"")))
                .andExpect(content().string(
                        containsString("\"temperature\":0.3")))
                .andRespond(withSuccess(auditResponse(true),
                        MediaType.APPLICATION_JSON));

        AiCommentServiceImpl target = service(
                properties, textRestTemplate, imageRestTemplate, resolver);
        AiCommentAuditResult result = target.auditComment(comment(
                "看看这个表情包[:sticker:" + stickerId + ":png:]"));

        assertTrue(result.isApproved());
        server.verify();
    }

    @Test
    void externalLinksAreRejectedWithoutAskingTheModel() {
        // 10-06 以前靠模型看到网址、按「外部链接」拒，不是硬规则；外站图片、文字里的网址都算
        AiCommentProperties properties = properties();
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(restTemplate).build();
        for (String content : new String[]{
                "好看&lt;img src=&quot;https://img1.baidu.com/it/u=1.jpg&quot;&gt;",
                "我的网站 https://example.cn 欢迎来玩"}) {
            AiCommentAuditResult result = service(properties, restTemplate, null)
                    .auditComment(comment(content));
            assertEquals("EXTERNAL_LINK", result.getViolationType(), content);
            assertTrue(result.getRejectReason().contains("外部链接"), content);
        }
        server.verify();
    }

    @Test
    void theBloggerMayStillPostExternalImages() {
        AiCommentProperties properties = properties();
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andRespond(withSuccess(auditResponse(true),
                        MediaType.APPLICATION_JSON));
        Comments blogger = comment("<img src=\"https://img1.baidu.com/it/u=1.jpg\">");
        blogger.setIp(com.zou.blog.util.CommentOrigin.owner("1.2.3.4"));

        AiCommentAuditResult result = service(properties, restTemplate, null)
                .auditComment(blogger);

        assertTrue(result.isApproved());
        server.verify();
    }

    @Test
    void moreThanFourImagesAreRejectedInsteadOfReviewingOnlyTheFirstFour() {
        AiCommentProperties properties = properties();
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(restTemplate).build();
        StringBuilder content = new StringBuilder("五张图");
        for (int i = 1; i <= 5; i++) {
            content.append("<img src=\"https://media.example.com/comment-img/").append(i).append(".jpg\">");
        }
        AiCommentAuditResult result = service(properties, restTemplate, null)
                .auditComment(comment(content.toString()));

        assertEquals("TOO_MANY_IMAGES", result.getViolationType());
        server.verify();
    }

    @Test
    void imageTimeoutDiagnosticUsesTheImageSpecificTimeout() {
        AiCommentProperties properties = properties();
        properties.setTimeout(30000);
        properties.setImageTimeout(90000);
        String stickerId = "0123456789abcdef0123456789abcdef";
        String imageUrl = "https://www.dogetu.com/dogetu/images/emo_d/"
                + stickerId + ".png";
        CommentImageDataUrlResolver resolver =
                mock(CommentImageDataUrlResolver.class);
        when(resolver.resolveAll(Collections.singletonList(imageUrl)))
                .thenReturn(Collections.singletonList(
                        "data:image/png;base64,SU1BR0U="));

        RestTemplate imageRestTemplate = new RestTemplate();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(imageRestTemplate).build();
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andRespond(request -> {
                    throw new ResourceAccessException(
                            "Read timed out",
                            new SocketTimeoutException("Read timed out"));
                });

        AiCommentServiceImpl target = service(
                properties,
                new RestTemplate(),
                imageRestTemplate,
                resolver);
        AiCommentAuditResult result = target.auditComment(comment(
                "看看这个表情包[:sticker:" + stickerId + ":png:]"));

        assertEquals("AUDIT_FAILED", result.getViolationType());
        assertTrue(result.getRejectReason().contains("COMMENT_AI_TIMEOUT"));
        assertTrue(result.getRejectReason().contains("90000ms"));
        assertTrue(result.getRejectReason().contains("gpt-6-luna"));
        server.verify();
    }

    @Test
    void textReplyUsesPinnedZhiLunaRoute() {
        AiCommentProperties properties = properties();
        properties.setReplyQualityThreshold(0.0);
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(restTemplate).build();

        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andExpect(header(HttpHeaders.AUTHORIZATION,
                        "Bearer zhi-comment-key"))
                .andExpect(content().string(
                        containsString("\"model\":\"gpt-6-luna\"")))
                .andRespond(withSuccess(replyResponse(),
                        MediaType.APPLICATION_JSON));

        AiCommentServiceImpl target = service(properties, restTemplate, null);
        Comments textComment = comment("这篇文章很有帮助。");
        textComment.setParentId(-1);
        textComment.setEmail("reader@example.com");
        AiReplyResult result = target.generateReply(
                textComment,
                "测试文章",
                "这是一篇用于回归测试的文章。");

        assertTrue(result.isSuccess());
        assertEquals("gpt-6-luna", result.getModel());
        server.verify();
    }

    @Test
    void rejectsAnUntrustedCommentEndpointBeforeSending() {
        AiCommentProperties properties = properties();
        properties.setBaseUrl("https://example.com/v1");

        AiCommentAuditResult result = service(
                properties, new RestTemplate(), null)
                .auditComment(comment("正常留言"));

        assertEquals("AUDIT_FAILED", result.getViolationType());
        assertTrue(result.getRejectReason().contains(
                "COMMENT_AI_ENDPOINT_INVALID"));
    }

    @Test
    void rejectsAnyCommentModelOtherThanLuna() {
        AiCommentProperties properties = properties();
        properties.setModel("gpt-5.6-sol");

        AiCommentAuditResult result = service(
                properties, new RestTemplate(), null)
                .auditComment(comment("正常留言"));

        assertEquals("AUDIT_FAILED", result.getViolationType());
        assertTrue(result.getRejectReason().contains(
                "COMMENT_AI_MODEL_INVALID"));
    }

    private AiCommentProperties properties() {
        AiCommentProperties properties = new AiCommentProperties();
        properties.setAuditEnabled(true);
        properties.setEnableLocalFilter(false);
        properties.setMaxRetries(1);
        properties.setApiKey("zhi-comment-key");
        properties.setBaseUrl("https://zhi-api.com/v1");
        properties.setModel("gpt-6-luna");
        return properties;
    }

    private AiCommentServiceImpl service(
            AiCommentProperties properties,
            RestTemplate restTemplate,
            CommentImageDataUrlResolver resolver) {
        return service(properties, restTemplate, restTemplate, resolver);
    }

    private AiCommentServiceImpl service(
            AiCommentProperties properties,
            RestTemplate restTemplate,
            RestTemplate imageRestTemplate,
            CommentImageDataUrlResolver resolver) {
        AiCommentServiceImpl service = new AiCommentServiceImpl();
        ReflectionTestUtils.setField(
                service, "aiCommentProperties", properties);
        ReflectionTestUtils.setField(service, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(
                service, "imageRestTemplate", imageRestTemplate);
        ReflectionTestUtils.setField(
                service, "objectMapper", new ObjectMapper());
        EmojiService emojiService = mock(EmojiService.class);
        when(emojiService.getAvailableEmojiNames())
                .thenReturn(Collections.emptySet());
        ReflectionTestUtils.setField(
                service, "emojiService", emojiService);
        if (resolver != null) {
            ReflectionTestUtils.setField(
                    service, "commentImageDataUrlResolver", resolver);
        }
        return service;
    }

    private Comments comment(String content) {
        Comments comment = new Comments();
        comment.setId(1001);
        comment.setNickname("读者");
        comment.setContent(content);
        return comment;
    }

    private String auditResponse(boolean approved) {
        return "{\"choices\":[{\"message\":{\"content\":\""
                + "{\\\"approved\\\":" + approved
                + ",\\\"confidence\\\":0.96,\\\"reason\\\":\\\"\\\"}"
                + "\"}}]}";
    }

    private String replyResponse() {
        return "{\"choices\":[{\"message\":{\"content\":"
                + "\"{\\\"reply\\\":\\\"感谢你的认真留言。\\\","
                + "\\\"emojis\\\":[]}\"}}]}";
    }
}
