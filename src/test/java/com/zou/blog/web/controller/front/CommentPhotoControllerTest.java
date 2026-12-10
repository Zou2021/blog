package com.zou.blog.web.controller.front;

import com.zou.blog.service.image.CommentPhotoRateLimiter;
import com.zou.blog.service.image.CommentPhotoService;
import com.zou.blog.service.image.ImageUploadException;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommentPhotoControllerTest {

    private final CommentPhotoService service = mock(CommentPhotoService.class);
    private final CommentPhotoController controller = new CommentPhotoController(service);
    private final MockMultipartFile file = new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{1, 2, 3});

    @Test
    void onlyPagesOfThisSiteMayUpload() {
        assertThat(CommentPhotoController.fromThisSite(request("blog.example.com", "http://127.0.0.1:8091", null))).isTrue();
        assertThat(CommentPhotoController.fromThisSite(request("www.blog.example.com", null, "http://localhost:8091/post/x"))).isTrue();
        assertThat(CommentPhotoController.fromThisSite(request("blog.example.com", "https://evil.example", null))).isFalse();
        assertThat(CommentPhotoController.fromThisSite(request("blog.example.com", "http://127.0.0.1:8091.evil.example", null))).isFalse();
        assertThat(CommentPhotoController.fromThisSite(request("blog.example.com", null, null))).isFalse();
        assertThat(CommentPhotoController.fromThisSite(request("blog.example.com", "null", null))).isFalse();
    }

    @Test
    void clientIpComesFromNginxOnlyWhenTheRequestCameThroughIt() {
        MockHttpServletRequest viaNginx = request("blog.example.com", "http://127.0.0.1:8091", null);
        viaNginx.setRemoteAddr("127.0.0.1");
        viaNginx.addHeader("X-Real-IP", "8.8.8.8");
        assertThat(CommentPhotoController.clientIp(viaNginx)).isEqualTo("8.8.8.8");

        MockHttpServletRequest direct = request("blog.example.com", "http://127.0.0.1:8091", null);
        direct.setRemoteAddr("9.9.9.9");
        direct.addHeader("X-Real-IP", "1.1.1.1");
        assertThat(CommentPhotoController.clientIp(direct)).isEqualTo("9.9.9.9");
    }

    @Test
    void crossSiteRequestIsRefusedWithoutTouchingStorage() {
        ResponseEntity<Map<String, Object>> response = controller.upload(file, request("blog.example.com", "https://evil.example", null));

        assertThat(response.getStatusCodeValue()).isEqualTo(403);
        verify(service, never()).upload(any(), any());
    }

    @Test
    void successAndFailuresMapToStatusCodes() {
        MockHttpServletRequest ok = request("blog.example.com", "http://127.0.0.1:8091", null);
        ok.setRemoteAddr("127.0.0.1");
        ok.addHeader("X-Real-IP", "5.6.7.8");
        when(service.upload(any(), eq("5.6.7.8"))).thenReturn("https://media.example.com/comment-img/202609/a.jpg");
        ResponseEntity<Map<String, Object>> success = controller.upload(file, ok);
        assertThat(success.getStatusCodeValue()).isEqualTo(200);
        assertThat(success.getBody()).containsEntry("success", true)
                .containsEntry("url", "https://media.example.com/comment-img/202609/a.jpg");

        when(service.upload(any(), any())).thenThrow(new CommentPhotoRateLimiter.RateLimitedException("上传太频繁了"));
        assertThat(controller.upload(file, ok).getStatusCodeValue()).isEqualTo(429);

        CommentPhotoService tooLarge = mock(CommentPhotoService.class);
        when(tooLarge.upload(any(), any())).thenThrow(new CommentPhotoService.TooLargeException("图片超过 5 MB"));
        assertThat(new CommentPhotoController(tooLarge).upload(file, ok).getStatusCodeValue()).isEqualTo(413);

        CommentPhotoService broken = mock(CommentPhotoService.class);
        when(broken.upload(any(), any())).thenThrow(new ImageUploadException("上传七牛失败（HTTP 500）", new RuntimeException()));
        ResponseEntity<Map<String, Object>> upstream = new CommentPhotoController(broken).upload(file, ok);
        assertThat(upstream.getStatusCodeValue()).isEqualTo(502);
        assertThat(upstream.getBody()).containsEntry("message", "图片上传失败，请稍后再试");
    }

    private static MockHttpServletRequest request(String host, String origin, String referer) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/comments/images");
        request.addHeader("Host", host);
        if (origin != null) {
            request.addHeader("Origin", origin);
        }
        if (referer != null) {
            request.addHeader("Referer", referer);
        }
        return request;
    }
}
