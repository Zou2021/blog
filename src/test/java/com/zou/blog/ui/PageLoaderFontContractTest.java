package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageLoaderFontContractTest {

    @Test
    void headerPreloadsFirstPaintFonts() throws IOException {
        String header = readResource("templates/themes/pinghsu/header.html");

        // 预载站点用字子集（单文件覆盖全站），不再预载上游那两个按 Unicode 范围切的分片
        assertTrue(header.contains("lxgwwenkaiscreen-site-"));
        assertFalse(header.contains("lxgwwenkaiscreen-subset-117.woff2"));
        // Inter 现在仅作后备，不能再抢占实际首屏中英文字体的加载优先级。
        assertFalse(header.contains("InterVariable-latin.woff2"));
        assertTrue(header.contains("as=\"font\" type=\"font/woff2\" crossorigin=\"anonymous\""));
    }

    @Test
    void sharedLoaderWorksBeforeFontsAndRespectsReducedMotion() throws IOException {
        String navigation=readResource("static/js/site-navigation.js");
        String css=readResource("static/css/blog-navigation.css");
        assertTrue(navigation.contains("DOMContentLoaded"));
        assertFalse(navigation.contains("document.fonts"));
        assertTrue(css.contains("prefers-reduced-motion: reduce"));
        assertTrue(css.contains("pointer-events: none"));
    }

    private String readResource(String path) throws IOException {
        if (path.startsWith("templates/")) return TemplateResources.read(path);
        InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new IOException("测试资源不存在: " + path);
        }

        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
