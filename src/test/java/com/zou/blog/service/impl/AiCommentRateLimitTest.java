package com.zou.blog.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiCommentAuditResult;
import com.zou.blog.service.EmojiService;
import com.zou.blog.service.impl.aicomment.AiCommentDiagnostics;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 2026-10-10：限流（429 且没提额度）是一时的，照常重试；只有额度、余额用完才一次都不再试。
 * 以前 429、以及任何带 exceeded 的错误（如上下文超长）都当成额度用完，直接放弃。
 */
class AiCommentRateLimitTest {

    private final AiCommentDiagnostics diagnostics =
            new AiCommentDiagnostics(new AiCommentProperties(), new ObjectMapper());

    @Test
    void onlyExhaustedCreditStopsRetrying() {
        assertFalse(diagnostics.isQuotaExceeded(error(HttpStatus.TOO_MANY_REQUESTS,
                "{\"error\":{\"message\":\"Rate limit reached for requests\"}}")));
        assertFalse(diagnostics.isQuotaExceeded(error(HttpStatus.TOO_MANY_REQUESTS, "")));
        assertFalse(diagnostics.isQuotaExceeded(new IllegalStateException("maximum context length exceeded")));
        assertFalse(diagnostics.isQuotaExceeded(new IllegalStateException("read timeout exceeded")));

        assertTrue(diagnostics.isQuotaExceeded(error(HttpStatus.TOO_MANY_REQUESTS,
                "{\"error\":{\"message\":\"You exceeded your current quota\",\"code\":\"insufficient_quota\"}}")));
        assertTrue(diagnostics.isQuotaExceeded(error(HttpStatus.PAYMENT_REQUIRED, "")));
        assertTrue(diagnostics.isQuotaExceeded(error(HttpStatus.FORBIDDEN, "{\"error\":{\"message\":\"账户余额不足\"}}")));
        assertTrue(diagnostics.isQuotaExceeded(new IllegalStateException("billing hard limit reached")));
    }

    @Test
    void rateLimitedRequestIsRetriedAndSucceeds() {
        AiCommentProperties properties = properties();
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(ExpectedCount.once(), requestTo(properties.getChatCompletionsUrl()))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Rate limit reached\"}}"));
        server.expect(ExpectedCount.once(), requestTo(properties.getChatCompletionsUrl()))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":"
                        + "\"{\\\"approved\\\":true,\\\"confidence\\\":0.95}\"}}]}", MediaType.APPLICATION_JSON));

        AiCommentAuditResult result = service(properties, rest).auditComment(comment());

        assertTrue(result.isApproved());
        server.verify();
    }

    @Test
    void exhaustedQuotaIsNotRetried() {
        AiCommentProperties properties = properties();
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(ExpectedCount.once(), requestTo(properties.getChatCompletionsUrl()))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"insufficient_quota\"}}"));

        AiCommentAuditResult result = service(properties, rest).auditComment(comment());

        assertEquals("AUDIT_FAILED", result.getViolationType());
        assertTrue(result.getRejectReason().contains("[COMMENT_AI_HTTP_429]"), result.getRejectReason());
        server.verify();
    }

    private static HttpClientErrorException error(HttpStatus status, String body) {
        return HttpClientErrorException.create(status, status.getReasonPhrase(), new HttpHeaders(),
                body.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
    }

    private static AiCommentProperties properties() {
        AiCommentProperties properties = new AiCommentProperties();
        properties.setAuditEnabled(true);
        properties.setEnableLocalFilter(false);
        properties.setMaxRetries(2);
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

    private static Comments comment() {
        Comments comment = new Comments();
        comment.setId(1001);
        comment.setNickname("读者");
        comment.setContent("一条普通留言");
        return comment;
    }
}
