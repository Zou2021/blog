package com.zou.blog.service.impl;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 多模态请求里 image_url.detail 的取值。
 *
 * <p>上游只接受 low / high。对 original 和 auto 都直接返回
 * {@code 400 invalid params, invalid image detail}，请求两秒内就被拒，
 * 表现为"表情包评论审核失败"。2026-08-06 起一直传的是 original，
 * 期间所有带图评论的审核都没成功过。</p>
 *
 * <p>表情包上多半带文字，用 high 才读得准，图本身也就几 KB。</p>
 */
class CommentImageDetailContractTest {

    @Test
    void imageDetailUsesAValueTheUpstreamAccepts() throws IOException {
        String source = read(
                "src/main/java/com/zou/blog/service/impl/aicomment/AiChatMessages.java");

        assertTrue(source.contains("IMAGE_DETAIL = \"high\""),
                "detail 应为 high");
        assertFalse(source.contains("\"detail\", \"original\""),
                "original 会被上游 400 拒绝");
        assertFalse(source.contains("\"detail\", \"auto\""),
                "auto 同样会被这家上游拒绝");
    }

    private static String read(String path) throws IOException {
        Path file = Paths.get(path);
        if (!Files.exists(file)) {
            file = Paths.get("blog").resolve(path);
        }
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
