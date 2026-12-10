package com.zou.blog.web.controller.front;

import com.zou.blog.service.image.CommentPhotoRateLimiter;
import com.zou.blog.service.image.CommentPhotoService;
import com.zou.blog.service.image.ImageUploadException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 留言框「图片」按钮：访客上传照片，返回外链，由前端写进留言内容。
 *
 * <p>留言是匿名的，没有 CSRF 令牌可用；这里要求请求来自本站页面（Origin / Referer 与 Host 一致），
 * 再加按访客限流、文件头校验、大小上限。</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/comments")
public class CommentPhotoController {

    private final CommentPhotoService photoService;

    private final CommentPhotoParts parts = new CommentPhotoParts();

    public CommentPhotoController(CommentPhotoService photoService) {
        this.photoService = photoService;
    }

    @PostMapping("/images")
    public ResponseEntity<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                                      HttpServletRequest request) {
        return receive(request, client -> photoService.upload(file.getBytes(), client), file.getSize());
    }

    @PostMapping("/images/parts")
    public ResponseEntity<Map<String, Object>> part(@RequestParam("id") UUID id, @RequestParam("size") int size,
                                                    @RequestParam("offset") int offset, @RequestParam("file") MultipartFile file,
                                                    HttpServletRequest request) {
        return receive(request, client -> {
            if (file.getSize() > CommentPhotoParts.PART_BYTES)
                throw new CommentPhotoService.TooLargeException("图片分片过大");
            return parts.accept(id, client, size, offset, file.getBytes(), photoService);
        }, size);
    }

    @PostMapping("/images/parts/cancel")
    public ResponseEntity<Void> cancel(@RequestParam("id") UUID id, HttpServletRequest request) {
        if (!fromThisSite(request)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        parts.cancel(id, clientIp(request));
        return ResponseEntity.noContent().build();
    }

    @Scheduled(fixedDelay = 60000)
    public void expireIncompleteUploads() {
        parts.expire();
    }

    private interface Upload {
        String apply(String client) throws IOException;
    }

    private ResponseEntity<Map<String, Object>> receive(HttpServletRequest request, Upload upload, long size) {
        if (!fromThisSite(request)) return failure(HttpStatus.FORBIDDEN, "请在本站页面里上传");
        try {
            String url = upload.apply(clientIp(request));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("success", true);
            if (url != null) {
                body.put("url", url);
                log.info("留言图片上传完成 ({} 字节)", size);
            }
            return ResponseEntity.ok(body);
        } catch (CommentPhotoParts.Expired e) {
            return failure(HttpStatus.GONE, e.getMessage());
        } catch (CommentPhotoRateLimiter.RateLimitedException e) {
            log.warn("留言照片上传被限流: {}", e.getMessage());
            return failure(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
        } catch (CommentPhotoService.TooLargeException e) {
            return failure(HttpStatus.PAYLOAD_TOO_LARGE, e.getMessage());
        } catch (ImageUploadException e) {
            if (e.getCause() != null) {
                log.warn("留言照片上传失败: {}", e.getMessage(), e.getCause());
                return failure(HttpStatus.BAD_GATEWAY, "图片上传失败，请稍后再试");
            }
            return failure(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (IOException e) {
            log.warn("读取留言照片失败", e);
            return failure(HttpStatus.BAD_REQUEST, "读取图片失败，请重试");
        }
    }

    /** Origin（没有就看 Referer）的主机必须与 Host 一致：只接受本站页面发起的上传。 */
    static boolean fromThisSite(HttpServletRequest request) {
        String host = request.getHeader("Host");
        if (host == null || host.isEmpty()) {
            return false;
        }
        String source = request.getHeader("Origin");
        if (source == null || source.isEmpty() || "null".equals(source)) {
            source = request.getHeader("Referer");
        }
        if (source == null || source.isEmpty()) {
            return false;
        }
        try {
            URI uri = URI.create(source.trim());
            String sourceHost = uri.getHost();
            if (sourceHost == null) {
                return false;
            }
            if (uri.getPort() > 0) {
                sourceHost = sourceHost + ":" + uri.getPort();
            }
            return sourceHost.toLowerCase(Locale.ROOT).equals(host.trim().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** 应用只监听 127.0.0.1，由 nginx 转发；nginx 用 $remote_addr 覆盖 X-Real-IP，客户端伪造不了。 */
    static String clientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        String realIp = request.getHeader("X-Real-IP");
        boolean fromProxy = "127.0.0.1".equals(remote) || "0:0:0:0:0:0:0:1".equals(remote) || "::1".equals(remote);
        if (fromProxy && realIp != null && !realIp.trim().isEmpty()) {
            return realIp.trim();
        }
        return remote;
    }

    private static ResponseEntity<Map<String, Object>> failure(HttpStatus status, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("message", message);
        return ResponseEntity.status(status).body(body);
    }
}
