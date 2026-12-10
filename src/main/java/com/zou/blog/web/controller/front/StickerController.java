package com.zou.blog.web.controller.front;

import com.zou.blog.service.DoutuStickerService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Collections;
import java.util.Map;

@RestController
@RequestMapping("/api/stickers")
public class StickerController {

    private final DoutuStickerService stickerService;

    public StickerController(DoutuStickerService stickerService) {
        this.stickerService = stickerService;
    }

    @GetMapping
    public DoutuStickerService.StickerPage getStickers(
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "page", defaultValue = "1") int page) {
        return stickerService.getStickers(keyword, page);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleInvalidRequest(
            IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(
                Collections.singletonMap("message", exception.getMessage()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, String>> handleInvalidParameterType(
            MethodArgumentTypeMismatchException exception) {
        return ResponseEntity.badRequest().body(
                Collections.singletonMap("message", "页码格式不正确"));
    }

    @ExceptionHandler(DoutuStickerService.StickerFeedUnavailableException.class)
    public ResponseEntity<Map<String, String>> handleUpstreamUnavailable(
            DoutuStickerService.StickerFeedUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(
                Collections.singletonMap("message", exception.getMessage()));
    }
}
