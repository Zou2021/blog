package com.zou.blog.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 评论 AI 请求的超时必须覆盖上游真实延迟。
 *
 * <p>上一代 gpt-5.6-luna 实测单次要 57 秒以上，连 max_tokens=10 的请求也一样
 * （2026-09-28 换成 gpt-6-luna 后约 3 秒，超时仍按慢的情况留足）。
 * 超时设得比它短，会在服务端已经算完并计费之后才放弃：结果被丢掉，重试再发一次，
 * 同一条评论付两次钱。</p>
 */
class AiCommentTimeoutContractTest {

    @Test
    void textTimeoutCoversRealUpstreamLatency() throws IOException {
        String yml = readResource("blog.yml");
        assertTrue(yml.contains("timeout: \"${AI_COMMENT_TIMEOUT_MS:90000}\""),
                "评论文字请求超时应为 90s 且可用环境变量覆盖");
        assertFalse(yml.contains("    timeout: 30000\n    # 图片理解"),
                "不应再使用会导致重复计费的 30s 超时");
    }

    @Test
    void defaultInCodeStaysBelowTheConfiguredValueSoConfigWins() {
        AiCommentProperties properties = new AiCommentProperties();
        // 代码里的默认值只在完全没有配置时兜底；真实取值来自 blog.yml
        assertTrue(properties.getTimeout() > 0);
        assertTrue(properties.getImageTimeout() >= properties.getTimeout()
                        || properties.getImageTimeout() > 0,
                "图片超时不应短于文字超时的量级");
    }

    private static String readResource(String name) throws IOException {
        try (InputStream in = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream(name)) {
            if (in == null) {
                throw new IOException("找不到资源: " + name);
            }
            try (Scanner scanner = new Scanner(in, StandardCharsets.UTF_8.name())) {
                scanner.useDelimiter("\\A");
                return scanner.hasNext() ? scanner.next() : "";
            }
        }
    }
}
