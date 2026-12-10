package com.zou.blog.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CommentQqNicknameServiceTest {
    @Test
    void returnsAndCachesOnlyTheNickname() throws Exception {
        try (MockWebServer upstream = new MockWebServer()) {
            upstream.enqueue(new MockResponse().setBody(
                    "{\"code\":\"200\",\"data\":{\"name\":\" 一只小猫 \",\"headurl\":\"ignored\"}}"));
            CommentQqNicknameService service = client(upstream);

            assertEquals("一只小猫", service.findNickname("123456789"));
            assertEquals("一只小猫", service.findNickname("123456789"));
            assertEquals("/profile?qq=123456789", upstream.takeRequest().getPath());
            assertEquals(1, upstream.getRequestCount());
        }
    }

    @Test
    void failuresAndMalformedValuesLeaveTheFieldAvailableForManualInput() throws Exception {
        try (MockWebServer upstream = new MockWebServer()) {
            upstream.enqueue(new MockResponse().setResponseCode(503));
            upstream.enqueue(new MockResponse().setBody("{\"code\":200,\"data\":{\"name\":12}}"));
            upstream.enqueue(new MockResponse().setBody("{\"code\":200,\"data\":{\"name\":\"恢复后姓名\"}}"));
            CommentQqNicknameService service = client(upstream);

            assertNull(service.findNickname("12345&url=local"));
            assertNull(service.findNickname("123456789"));
            assertNull(service.findNickname("123456789"));
            assertEquals("恢复后姓名", service.findNickname("123456789"));
            assertEquals(3, upstream.getRequestCount());
        }
    }

    private CommentQqNicknameService client(MockWebServer upstream) {
        return new CommentQqNicknameService(new ObjectMapper(),
                new OkHttpClient.Builder().followRedirects(false).build(), upstream.url("/profile"));
    }
}
