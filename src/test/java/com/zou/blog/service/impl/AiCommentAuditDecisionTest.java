package com.zou.blog.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.email.EmailService;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiCommentAuditResult;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.model.enums.EmailNotificationType;
import com.zou.blog.service.CommentService;
import com.zou.blog.service.EmojiService;
import com.zou.blog.util.CommentAuditStatusCodec;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 2026-10-10 评论审核的判定修正：模型拿不准、没按格式回答、回了空内容时一律交人工（AUDIT_FAILED），
 * 不再替模型放行；配置里的置信度门槛和重试间隔真正生效；敏感词跟着配置走；parentId 为空不再中断流程。
 */
class AiCommentAuditDecisionTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    // ---------------- 模型给出了明确结论 ----------------

    @Test
    void confidentApprovalAndRejectionAreTakenAsIs() {
        AiCommentAuditResult approved = audit(modelSays("{\"approved\":true,\"confidence\":0.95,\"reason\":\"\"}"));
        assertTrue(approved.isApproved());
        assertEquals(0.95, approved.getConfidence(), 1e-9);

        AiCommentAuditResult rejected = audit(modelSays("{\"approved\":false,\"confidence\":0.9,\"reason\":\"广告营销\"}"));
        assertFalse(rejected.isApproved());
        assertEquals("POLICY_VIOLATION", rejected.getViolationType());
        assertEquals("广告营销", rejected.getRejectReason());

        AiCommentAuditResult noReason = audit(modelSays("```json\n{\"approved\":false,\"confidence\":0.9}\n```"));
        assertEquals("POLICY_VIOLATION", noReason.getViolationType());
        assertEquals("内容不符合社区规范", noReason.getRejectReason());
    }

    @Test
    void confidenceExactlyAtTheThresholdCounts() {
        assertTrue(audit(modelSays("{\"approved\":true,\"confidence\":0.7}")).isApproved());
    }

    @Test
    void sendsPolicyAsSystemAndEscapedCommentOnlyAsUserData() throws Exception {
        AiCommentProperties properties = properties();
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andExpect(request -> {
                    byte[] body = ((org.springframework.mock.http.client.MockClientHttpRequest) request).getBodyAsBytes();
                    com.fasterxml.jackson.databind.JsonNode messages = JSON.readTree(body).path("messages");
                    assertEquals("system", messages.path(0).path("role").asText());
                    assertTrue(messages.path(0).path("content").asText().contains("审核证据"));
                    assertFalse(messages.path(0).path("content").asText().contains("USER_MARKER"));
                    assertEquals("user", messages.path(1).path("role").asText());
                    String input = messages.path(1).path("content").asText();
                    assertTrue(input.contains("USER_MARKER"));
                    assertTrue(input.contains("<review-input>"));
                    assertFalse(input.contains("审核证据"));
                })
                .andRespond(withSuccess(modelSays("{\"approved\":true,\"confidence\":0.9}"),
                        MediaType.APPLICATION_JSON));
        assertTrue(service(properties, rest).auditComment(comment("USER_MARKER")).isApproved());
        server.verify();
    }

    // ---------------- 拿不准：交人工，不再放行 ----------------

    @Test
    void lowConfidenceGoesToManualReviewInEitherDirection() {
        for (String body : new String[]{
                "{\"approved\":true,\"confidence\":0.6}",
                "{\"approved\":false,\"confidence\":0.5,\"reason\":\"疑似广告\"}"}) {
            AiCommentAuditResult result = audit(modelSays(body));
            assertManualReview(result, "COMMENT_AI_LOW_CONFIDENCE", body);
            assertTrue(result.getRejectReason().contains("低于门槛 0.70"), result.getRejectReason());
        }
    }

    @Test
    void thresholdComesFromConfiguration() {
        AiCommentProperties properties = properties();
        properties.setAuditConfidenceThreshold(0.97);
        assertManualReview(audit(properties, modelSays("{\"approved\":true,\"confidence\":0.96}")),
                "COMMENT_AI_LOW_CONFIDENCE", "0.96 < 0.97");
        properties.setAuditConfidenceThreshold(0.5);
        assertTrue(audit(properties, modelSays("{\"approved\":true,\"confidence\":0.6}")).isApproved());
    }

    @Test
    void proseAnswersAreNoLongerGuessedFromKeywords() {
        // 「内容不合规」含「合规」，以前按关键词先匹配到「合规」直接放行 0.8
        for (String prose : new String[]{"内容不合规", "审核通过", "不符合社区规范", "未通过", "无法判断"}) {
            assertManualReview(audit(modelSays(prose)), "COMMENT_AI_OUTPUT_INVALID", prose);
        }
    }

    @Test
    void malformedOrIncompleteJsonGoesToManualReview() {
        assertManualReview(audit(modelSays("{\"approved\":true,")), "COMMENT_AI_OUTPUT_INVALID", "截断");
        assertManualReview(audit(modelSays("{\"approved\": maybe}")), "COMMENT_AI_RESPONSE_JSON_INVALID", "坏 JSON");
        assertManualReview(audit(modelSays("{\"approved\":true}")), "COMMENT_AI_OUTPUT_INVALID", "缺置信度");
        assertManualReview(audit(modelSays("{\"confidence\":0.9}")), "COMMENT_AI_OUTPUT_INVALID", "缺结论");
        assertManualReview(audit(modelSays("{\"approved\":\"true\",\"confidence\":0.9}")),
                "COMMENT_AI_OUTPUT_INVALID", "结论不是布尔");
        assertManualReview(audit(modelSays("{\"approved\":true,\"confidence\":\"0.9\"}")),
                "COMMENT_AI_OUTPUT_INVALID", "置信度不是数字");
    }

    @Test
    void nullContentIsEmptyNotTheWordNull() {
        // 以前 "content": null 被读成字符串 "null"，当成模型回答、默认放行
        AiCommentProperties properties = properties();
        properties.setMaxRetries(2);
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(ExpectedCount.times(2), requestTo(properties.getChatCompletionsUrl()))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":null},\"finish_reason\":\"stop\"}]}",
                        MediaType.APPLICATION_JSON));

        AiCommentAuditResult result = service(properties, rest).auditComment(comment("一条普通留言"));

        assertManualReview(result, "COMMENT_AI_EMPTY_FINAL_CONTENT", "content null");
        server.verify();
    }

    // ---------------- 重试间隔 ----------------

    @Test
    void retriesWaitTheConfiguredInterval() {
        AiCommentProperties properties = properties();
        properties.setMaxRetries(3);
        properties.setRetryInterval(150);
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        List<Long> requestTimes = Collections.synchronizedList(new ArrayList<>());
        server.expect(ExpectedCount.times(3), requestTo(properties.getChatCompletionsUrl()))
                .andRespond(request -> {
                    requestTimes.add(System.nanoTime());
                    return withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("{}").createResponse(request);
                });

        AiCommentAuditResult result = service(properties, rest).auditComment(comment("一条普通留言"));

        assertManualReview(result, "COMMENT_AI_HTTP_500", "三次都失败");
        // 只断言下限：机器忙时只会更慢，不会误报
        assertTrue((requestTimes.get(1) - requestTimes.get(0)) / 1_000_000 >= 140, "第一次重试前要等");
        assertTrue((requestTimes.get(2) - requestTimes.get(1)) / 1_000_000 >= 140, "第二次重试前要等");
        server.verify();
    }

    @Test
    void noWaitAfterTheLastAttempt() {
        // 间隔设得很长：要是最后一次失败后还睡，这里就要等 10 秒
        AiCommentProperties properties = properties();
        properties.setMaxRetries(1);
        properties.setRetryInterval(10_000);
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(ExpectedCount.once(), requestTo(properties.getChatCompletionsUrl()))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("{}"));

        long start = System.nanoTime();
        assertManualReview(service(properties, rest).auditComment(comment("一条普通留言")),
                "COMMENT_AI_HTTP_500", "只试一次");
        assertTrue((System.nanoTime() - start) / 1_000_000 < 5_000, "最后一次失败后不应再等");
        server.verify();
    }

    @Test
    void interruptedThreadStopsRetrying() {
        AiCommentProperties properties = properties();
        properties.setMaxRetries(3);
        properties.setRetryInterval(10_000);
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(ExpectedCount.once(), requestTo(properties.getChatCompletionsUrl()))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("{}"));

        Thread.currentThread().interrupt();
        try {
            long start = System.nanoTime();
            AiCommentAuditResult result = service(properties, rest).auditComment(comment("一条普通留言"));
            assertManualReview(result, "COMMENT_AI_HTTP_502", "中断");
            assertTrue((System.nanoTime() - start) / 1_000_000 < 5_000, "不应真的等 10 秒");
            assertTrue(Thread.currentThread().isInterrupted(), "中断标记要保留给上层");
        } finally {
            Thread.interrupted();
        }
        server.verify();
    }

    // ---------------- 本地敏感词 ----------------

    @Test
    void sensitiveWordsFollowConfigurationChanges() {
        AiCommentProperties properties = properties();
        properties.setEnableLocalFilter(true);
        properties.setSensitiveWords(new ArrayList<>(Arrays.asList("加微信")));
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(ExpectedCount.times(2), requestTo(properties.getChatCompletionsUrl()))
                .andRespond(withSuccess(modelSays("{\"approved\":true,\"confidence\":0.95}"), MediaType.APPLICATION_JSON));
        AiCommentServiceImpl service = service(properties, rest);

        assertEquals("SENSITIVE_WORD", service.auditComment(comment("快来加微信")).getViolationType());
        assertTrue(service.auditComment(comment("快来加QQ")).isApproved());

        properties.setSensitiveWords(new ArrayList<>(Arrays.asList("加QQ")));
        assertEquals("SENSITIVE_WORD", service.auditComment(comment("快来加qq")).getViolationType());
        assertTrue(service.auditComment(comment("快来加微信")).isApproved());
        server.verify();
    }

    // ---------------- parentId 为空 / 评论为空 ----------------

    @Test
    void approvedCommentWithoutParentIdIsTreatedAsTopLevel() {
        CommentsMapper mapper = mock(CommentsMapper.class);
        CommentService comments = mock(CommentService.class);
        EmailService email = mock(EmailService.class);
        ArticleMapper articles = mock(ArticleMapper.class);
        Article article = new Article();
        article.setId(42);
        article.setArticleTitle("文章");
        article.setArticleUrl("post");
        when(articles.selectById(42)).thenReturn(article);
        AiCommentProperties properties = properties();
        properties.setReplyEnabled(false);
        AiCommentServiceImpl service = spy(new AiCommentServiceImpl());
        ReflectionTestUtils.setField(service, "commentsMapper", mapper);
        ReflectionTestUtils.setField(service, "commentService", comments);
        ReflectionTestUtils.setField(service, "emailService", email);
        ReflectionTestUtils.setField(service, "articleMapper", articles);
        ReflectionTestUtils.setField(service, "aiCommentProperties", properties);

        Comments comment = comment("没有 parentId 的老数据");
        comment.setId(9);
        comment.setBlogId(42);
        comment.setParentId(null);
        comment.setIp(CommentAuditStatusCodec.encode("1.2.3.4", CommentAuditStatus.PENDING, null));
        comment.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(CommentAuditStatus.PENDING));
        when(mapper.selectById(9)).thenReturn(comment);
        doReturn(AiCommentAuditResult.success(0.95)).when(service).auditComment(comment);
        when(comments.transitionAuditStatus(9, CommentAuditStatus.AI_REPLY_PENDING, null,
                CommentAuditStatus.PENDING, CommentAuditStatus.AUDIT_FAILED)).thenReturn(true);

        when(comments.transitionAuditStatus(9,CommentAuditStatus.AI_REPLYING,null,CommentAuditStatus.AI_REPLY_PENDING)).thenReturn(true);
        when(comments.completeAiReply(eq(9),any())).thenAnswer(i->{((Comments)i.getArgument(1)).setId(10);return true;});
        doReturn(AiReplyResult.success("这是用于验证顶级留言流程的完整回复。","unit",1.0)).when(service).generateReply(comment);
        // 以前在 getParentId() == -1 处空指针，状态已改成通过却返回 false、不通知也不回复
        assertTrue(service.processComment(9));
        verify(comments).transitionAuditStatus(9, CommentAuditStatus.AI_REPLY_PENDING, null,
                CommentAuditStatus.PENDING, CommentAuditStatus.AUDIT_FAILED);
        // 走的是顶级留言那一支：通知博主，而不是去找父评论作者
        verify(email).sendInteractionEmail(eq("comment:9:blogger"),
                eq(EmailNotificationType.BLOGGER_NEW_COMMENT), any());
        verify(mapper, never()).selectById((Integer) null);
        verify(email, never()).sendInteractionEmail(startsWith("comment:9:parent"), any(), any());
    }

    @Test
    void threadRootIsFoundEvenWhenAnAncestorHasNoParentId() {
        // 老数据：顶级留言 A 的 parent_id 为 NULL，回复 B 挂在 A 下。SQL 只认 parent_id = -1，返回 null 后走 Java 逐级往上找，
        // 以前在 A 这一级拆箱 null 空指针（状态轮询、后台列表、邮件里的楼层链接都会受影响）
        CommentsMapper mapper = mock(CommentsMapper.class);
        CommentServiceImpl comments = new CommentServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(comments, "imageUsage", org.mockito.Mockito.mock(com.zou.blog.service.image.ImageUsageIndex.class));
        ReflectionTestUtils.setField(comments, "commentsMapper", mapper);
        Comments root = new Comments();
        root.setId(100);
        root.setParentId(null);
        Comments reply = new Comments();
        reply.setId(101);
        reply.setParentId(100);
        when(mapper.findThreadId(anyInt())).thenReturn(null);
        when(mapper.selectById(100)).thenReturn(root);
        when(mapper.selectById(101)).thenReturn(reply);

        assertEquals(Integer.valueOf(100), comments.findThreadId(101));
        assertEquals(Integer.valueOf(100), comments.findThreadId(100));
    }

    @Test
    void replyForMissingCommentFailsCleanly() {
        AiCommentServiceImpl service = service(properties(), new RestTemplate());
        ReflectionTestUtils.setField(service, "articleMapper", mock(ArticleMapper.class));
        AiReplyResult result = service.generateReply((Comments) null);
        assertFalse(result.isSuccess());
        assertEquals("评论信息不完整", result.getErrorMessage());
    }

    // ---------------- 工具 ----------------

    private static void assertManualReview(AiCommentAuditResult result, String code, String label) {
        assertFalse(result.isApproved(), label);
        assertEquals("AUDIT_FAILED", result.getViolationType(), label);
        assertTrue(result.getRejectReason().contains("[" + code + "]"), label + " → " + result.getRejectReason());
    }

    private AiCommentAuditResult audit(String upstreamBody) {
        return audit(properties(), upstreamBody);
    }

    private AiCommentAuditResult audit(AiCommentProperties properties, String upstreamBody) {
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(ExpectedCount.once(), requestTo(properties.getChatCompletionsUrl()))
                .andRespond(withSuccess(upstreamBody, MediaType.APPLICATION_JSON));
        AiCommentAuditResult result = service(properties, rest).auditComment(comment("一条普通留言"));
        server.verify();
        return result;
    }

    /** 上游 chat/completions 的响应，模型回答为 content。 */
    private static String modelSays(String content) {
        ObjectNode root = JSON.createObjectNode();
        ObjectNode message = root.putArray("choices").addObject().putObject("message");
        message.put("content", content);
        return root.toString();
    }

    private static AiCommentProperties properties() {
        AiCommentProperties properties = new AiCommentProperties();
        properties.setAuditEnabled(true);
        properties.setEnableLocalFilter(false);
        properties.setMaxRetries(1);
        properties.setRetryInterval(0);
        properties.setApiKey("zhi-comment-key");
        properties.setBaseUrl("https://zhi-api.com/v1");
        properties.setModel("gpt-6-luna");
        return properties;
    }

    private static AiCommentServiceImpl service(AiCommentProperties properties, RestTemplate rest) {
        AiCommentServiceImpl service = new AiCommentServiceImpl();
        ReflectionTestUtils.setField(service, "aiCommentProperties", properties);
        ReflectionTestUtils.setField(service, "restTemplate", rest);
        ReflectionTestUtils.setField(service, "imageRestTemplate", rest);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());
        EmojiService emojiService = mock(EmojiService.class);
        when(emojiService.getAvailableEmojiNames()).thenReturn(Collections.emptySet());
        ReflectionTestUtils.setField(service, "emojiService", emojiService);
        return service;
    }

    private static Comments comment(String content) {
        Comments comment = new Comments();
        comment.setId(1001);
        comment.setNickname("读者");
        comment.setContent(content);
        return comment;
    }
}
