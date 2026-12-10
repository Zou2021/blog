package com.zou.blog.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.config.AiCommentHttpConfig;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiCommentAuditResult;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.service.CommentImageDataUrlResolver;
import com.zou.blog.service.EmojiService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@EnabledIfSystemProperty(named = "zhi.live.tests", matches = "true")
class AiCommentZhiLiveIntegrationTest {

    private static final String LIVE_MODEL = "gpt-6-luna";
    private static final String STICKER_ID =
            "0123456789abcdef0123456789abcdef";
    private static final String STICKER_URL =
            "https://www.dogetu.com/dogetu/images/emo_d/" + STICKER_ID + ".png";
    private static final String ONE_PIXEL_PNG =
            "data:image/png;base64,"
                    + "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwC"
                    + "AAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=";

    @Test
    void liveTextAuditAndReplyUseZhiLuna() {
        AiCommentServiceImpl service = service(properties());
        Comments comment = comment("这篇文章写得很清楚，感谢分享。");

        AiCommentAuditResult audit = service.auditComment(comment);
        assertTrue(audit.isApproved(), audit.getRejectReason());

        AiReplyResult reply = service.generateReply(
                comment,
                "真实接口回归测试",
                "文章介绍了如何通过自动化测试保障功能质量。");
        assertTrue(reply.isSuccess(), reply.getErrorMessage());
        assertEquals(LIVE_MODEL, reply.getModel());
        assertFalse(reply.getReplyContent().trim().isEmpty());
    }

    @Test
    void liveStickerAuditUsesTheSameZhiLunaRoute() {
        AiCommentServiceImpl service = service(properties());
        Comments comment = comment(
                "看看这个表情包[:sticker:" + STICKER_ID + ":png:]");

        AiCommentAuditResult audit = service.auditComment(comment);

        assertTrue(audit.isApproved(), audit.getRejectReason());
        assertFalse(audit.getRawResponse().trim().isEmpty());
    }

    private AiCommentProperties properties() {
        String apiKey = System.getenv("ZHI_API_KEY");
        if (apiKey == null || apiKey.trim().isEmpty()) {
            throw new IllegalStateException(
                    "ZHI_API_KEY is required when zhi.live.tests=true");
        }
        AiCommentProperties properties = new AiCommentProperties();
        properties.setApiKey(apiKey);
        properties.setBaseUrl("https://zhi-api.com/v1");
        properties.setModel(LIVE_MODEL);
        properties.setEnableLocalFilter(false);
        properties.setMaxRetries(1);
        properties.setTimeout(120000);
        properties.setImageTimeout(120000);
        properties.setReplyQualityThreshold(0.0);
        return properties;
    }

    private AiCommentServiceImpl service(AiCommentProperties properties) {
        AiCommentHttpConfig httpConfig = new AiCommentHttpConfig();
        RestTemplate textClient = httpConfig.aiCommentRestTemplate(properties);
        RestTemplate imageClient =
                httpConfig.aiCommentImageRestTemplate(properties);
        AiCommentServiceImpl service = new AiCommentServiceImpl();
        ReflectionTestUtils.setField(
                service, "aiCommentProperties", properties);
        ReflectionTestUtils.setField(service, "restTemplate", textClient);
        ReflectionTestUtils.setField(
                service, "imageRestTemplate", imageClient);
        ReflectionTestUtils.setField(
                service, "objectMapper", new ObjectMapper());

        EmojiService emojiService = mock(EmojiService.class);
        when(emojiService.getAvailableEmojiNames())
                .thenReturn(Collections.emptySet());
        ReflectionTestUtils.setField(
                service, "emojiService", emojiService);

        CommentImageDataUrlResolver imageResolver =
                mock(CommentImageDataUrlResolver.class);
        when(imageResolver.resolveAll(Collections.singletonList(STICKER_URL)))
                .thenReturn(Collections.singletonList(ONE_PIXEL_PNG));
        ReflectionTestUtils.setField(
                service, "commentImageDataUrlResolver", imageResolver);
        return service;
    }

    private Comments comment(String content) {
        Comments comment = new Comments();
        comment.setId(9001);
        comment.setParentId(-1);
        comment.setNickname("真实测试读者");
        comment.setEmail("live-test@example.com");
        comment.setContent(content);
        return comment;
    }
}
