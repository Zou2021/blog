package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DarkThemeVisualContractTest {

    @Test
    void darkThemeUsesReferenceGraphiteTokensWithoutChangingTheLightCanvas() throws IOException {
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(stylesheet.contains("--air-bg: #f7f8fb;"));
        assertTrue(stylesheet.contains("--air-bg: #232931;"));
        assertTrue(stylesheet.contains("--air-surface-solid: #2c333e;"));
        assertTrue(stylesheet.contains("--air-surface-raised: #364354;"));
        assertTrue(stylesheet.contains("--air-ink: #f3f4f6;"));
        assertTrue(stylesheet.contains("--air-primary: #539dfd;"));
        assertTrue(stylesheet.contains("background: var(--air-bg) !important;"));
    }

    @Test
    void darkThemeSeparatesReadingCardsFromTranslucentUtilityCards() throws IOException {
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(stylesheet.contains("background: rgba(35, 41, 49, .9) !important;"));
        assertTrue(stylesheet.contains("background: var(--air-surface) !important;"));
        assertTrue(stylesheet.contains("background: var(--air-surface-solid) !important;"));
        assertTrue(stylesheet.contains("Reading stays opaque; navigation and utility surfaces keep a restrained glass layer."));
        assertTrue(stylesheet.contains("inset 0 1px 0 rgba(255, 255, 255, .035)"));
    }

    @Test
    void homepageArchivesAndMermaidShareTheSameNightPalette() throws IOException {
        String home = readResource("static/css/home.css");
        String theme = readResource("static/css/themes/pinghsu/theme.css");
        String archives = readResource("static/css/archives.css");
        String mermaid = readResource("static/css/article-mermaid.css");

        assertTrue(home.contains("var(--air-ink)"));
        assertTrue(home.contains("var(--air-line)"));
        assertTrue(theme.contains("--air-bg:") && theme.contains("--air-surface-solid:"));
        assertTrue(theme.contains("data-blog-theme=\"dark\""));
        assertTrue(archives.contains("background: rgba(83, 157, 253, .28);"));
        assertTrue(archives.contains("backdrop-filter: blur(18px);"));
        assertTrue(mermaid.contains("background: #2c333e;"));
        assertTrue(mermaid.contains("background: rgba(24, 30, 38, 0.96);"));
    }

    @Test
    void themeToggleIsTheSunsetAndMoonriseSkyAndRunsOnTheCompositor() throws IOException {
        String script = readResource("static/js/blog-theme-transition.js");
        String stylesheet = readResource("static/css/airjournal.css");
        String template = readResource("templates/themes/pinghsu/header.html");

        // 2026-10-02 用户要回 9 月 30 日前的日月动画：天色渐变、星星淡入，太阳沿弧线落下、月亮升起（反向月落日出）
        assertTrue(script.contains("function celestialPosition(progress, width, height)"));
        assertTrue(script.contains("y: .18 * height + Math.pow(progress - .5, 2) * height * 2.4"));
        assertTrue(script.contains("const TRANSITION_DURATION = 1260;"));
        assertTrue(script.contains("const SKY_DURATION = 1000;"));
        assertTrue(script.contains("function drawSun(") && script.contains("function drawMoon("));
        assertFalse(script.contains("document.startViewTransition("));
        // 用户要求「确保动画流畅」：天空是两层渐变交叉淡入淡出、日月是只画一次的小图，全部是 transform / opacity 动画（合成线程），
        // 不再每帧在主线程重画整屏 canvas（低端手机 30 帧）
        assertTrue(script.contains("to.animate(skyFrames, timing)"));
        assertTrue(script.contains("leaving.element.animate(leavingFrames, timing)"));
        assertFalse(script.contains("window.requestAnimationFrame(paint)"));
        // 开了「减少动态效果」直接切换；样式由脚本注入（五套新主题不加载 airjournal.css）
        assertTrue(script.contains("prefers-reduced-motion: reduce"));
        assertTrue(script.contains("'.blog-theme-sky{position:fixed;inset:0;z-index:2147483600;"));
        assertFalse(stylesheet.contains("html.blog-theme-switching"));
        assertTrue(template.contains("/js/blog-theme-transition.js"));
        assertTrue(template.contains("initBlogThemeCelestialToggle();"));
    }

    @Test
    void articleAssistantMarkdownAndControlsRemainReadableInDarkMode() throws IOException {
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(stylesheet.contains("Article assistant: override the light-only Markdown rules declared in post.html."));
        assertTrue(stylesheet.contains(".ai-chat-message.ai .markdown-body h1"));
        assertTrue(stylesheet.contains(".ai-chat-message.ai .markdown-body code:not(pre code)"));
        assertTrue(stylesheet.contains("color: #9ec5ff !important;"));
        assertTrue(stylesheet.contains("background: #171d26 !important;"));
        assertFalse(stylesheet.contains(".ai-chat-action-btn.copied {"));
        assertTrue(stylesheet.contains(".ai-chat-loading-dots span"));
        assertTrue(stylesheet.contains("background: rgba(127, 29, 29, .18) !important;"));
    }

    @Test
    void darkHeaderSearchRemainsAnIconWithoutCircularChrome() throws IOException {
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(stylesheet.contains("Dark header search stays an icon-only action, matching the light theme."));
        assertTrue(stylesheet.contains("html[data-blog-theme=\"dark\"] .navbar-search-wrapper .search-trigger"));
        assertTrue(stylesheet.contains("border-color: transparent !important;"));
        assertTrue(stylesheet.contains("background: transparent !important;"));
        assertTrue(stylesheet.contains("box-shadow: none !important;"));
    }

    private String readResource(String path) throws IOException {
        if (path.startsWith("templates/")) return TemplateResources.read(path);
        InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new IOException("Missing test resource: " + path);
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
