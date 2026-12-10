package com.zou.blog.config;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

class AiCommentHttpConfigTest {

    @Test
    void commentClientsUseBackgroundReadBudgetsWithoutMutatingForegroundSettings() {
        AiCommentProperties properties = new AiCommentProperties();
        properties.setTimeout(30000);
        properties.setImageTimeout(90000);
        AiCommentHttpConfig config = new AiCommentHttpConfig();

        RestTemplate textClient = config.aiCommentRestTemplate(properties);
        RestTemplate imageClient =
                config.aiCommentImageRestTemplate(properties);

        assertNotSame(textClient, imageClient);
        assertEquals(30000, properties.getTimeout());
        assertEquals(90000, properties.getImageTimeout());
        assertEquals(30000, ReflectionTestUtils.getField(
                textClient.getRequestFactory(), "connectTimeout"));
        assertEquals(300000, ReflectionTestUtils.getField(
                textClient.getRequestFactory(), "readTimeout"));
        assertEquals(30000, ReflectionTestUtils.getField(
                imageClient.getRequestFactory(), "connectTimeout"));
        assertEquals(300000, ReflectionTestUtils.getField(
                imageClient.getRequestFactory(), "readTimeout"));
    }
}
