package com.zou.blog.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** 2026-09-23 第三轮优化里与部署相关的约定。 */
class DeploymentHardeningContractTest {

    @Test
    void adminSessionCookieIsHttpsOnlyAndSameSiteLax() throws IOException {
        String yml = read("src/main/resources/blog.yml");
        assertThat(yml).contains("secure: ${BLOG_SESSION_COOKIE_SECURE:true}").contains("same-site: lax");
    }

    /**
     * 两个 443 站点都要有重启维护页，并且只接管七个 Java 端口（2026-10-05 加了炊想小程序后端 recipe:8094）：
     * 抖音服务、Codex 转发等别的后端连不上时必须仍是 502，不能给 API 客户端返回一段 HTML。
     */
    @Test
    void bothHttpsServersShowTheRestartPageOnlyForJavaPorts() throws IOException {
        String nginx = read("../zjh/deploy/nginx.conf");
        assertThat(count(nginx, "error_page 502 = @java_restarting;")).isEqualTo(2);
        assertThat(count(nginx, "location @java_restarting {")).isEqualTo(2);
        Matcher ports = Pattern.compile("\\$upstream_addr !~ \"127\\\\\\.0\\\\\\.0\\\\\\.1:\\(([0-9|]+)\\)\"").matcher(nginx);
        int found = 0;
        while (ports.find()) {
            assertThat(ports.group(1).split("\\|")).containsExactlyInAnyOrder("8080", "8083", "8085", "8091", "8092", "8093", "8094");
            found++;
        }
        assertThat(found).isEqualTo(2);
        assertThat(nginx).contains("return 503 '<!doctype html>").contains("add_header Retry-After \"20\" always;");
        // 不拦截后端自己返回的错误
        assertThat(nginx).doesNotContain("proxy_intercept_errors on");
    }

    private static int count(String text, String needle) {
        int n = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
    }

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
    }
}
