package com.zou.blog.service;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okio.Buffer;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CommentQqAvatarServiceTest {
    @Test
    void relaysOnlyTheNumberWithFixedSizeAndEncodesTheImageBytes() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            String png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aZ1sAAAAASUVORK5CYII=";
            server.enqueue(new MockResponse().setBody(new Buffer().write(Base64.getDecoder().decode(png))));
            CommentQqAvatarService avatars = client(server);

            assertNull(avatars.findAvatar("123456&url=https://example.com"));
            assertEquals("data:image/png;base64," + png, avatars.findAvatar("123456"));
            assertEquals("/g?b=qq&nk=123456&s=100", server.takeRequest().getPath());
            assertEquals(1, server.getRequestCount());
        }
    }

    @Test
    void refusesNonImagesOversizedResponsesAndRedirects() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setHeader("Content-Type", "image/jpeg").setBody("<svg><script>0</script></svg>"));
            server.enqueue(new MockResponse().setChunkedBody(new Buffer().write(new byte[128 * 1024 + 1]), 4096));
            server.enqueue(new MockResponse().setResponseCode(302).setHeader("Location", server.url("/redirected")));
            CommentQqAvatarService avatars = client(server);

            assertNull(avatars.findAvatar("123456"));
            assertNull(avatars.findAvatar("123456"));
            assertNull(avatars.findAvatar("123456"));
            assertEquals(3, server.getRequestCount());
        }
    }

    private CommentQqAvatarService client(MockWebServer server) {
        return new CommentQqAvatarService(new OkHttpClient.Builder().followRedirects(false).build(), server.url("/g"));
    }
}
