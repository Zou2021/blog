package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-07：站点的 highlight.js 是 v9.9，只有 highlightBlock；五套新主题只认 v11 的 highlightElement，
 * 判断不成立就一块都不高亮——文章里的颜色全靠发布时存进正文的 span，没存的（如 nAXgI6THHb4）整篇无色。
 * 换 highlight.js 大版本前先看这里：云笺（pinghsu-footer-3.js）也在用 highlightBlock。
 */
class CodeHighlightContractTest {

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get("src/main/resources", path)), StandardCharsets.UTF_8);
    }

    @Test
    void everyThemeFallsBackToTheV9Api() throws IOException {
        assertThat(read("static/js/highlight.min.js")).startsWith("/*! highlight.js v9.");
        // 五套新主题共用 theme-kit.js 里的那一份，由 components/head.html 先于各主题脚本加载
        String kit = read("static/js/themes/theme-kit.js");
        assertThat(kit)
                .contains("var highlight = window.hljs && (window.hljs.highlightElement || window.hljs.highlightBlock);")
                .contains("highlight.call(window.hljs, block)")
                .doesNotContain("typeof window.hljs.highlightElement === 'function'");
        String head = read("templates/components/head.html");
        assertThat(head.indexOf("/js/themes/theme-kit.js")).isPositive();
        for (String theme : new String[]{"firefly", "paper", "pictorial", "bento", "galaxy"}) {
            assertThat(read("static/js/themes/" + theme + ".js")).as(theme).contains("ThemeKit.onReady(")
                    .doesNotContain("window.hljs");
            assertThat(read("templates/themes/" + theme + "/header.html").indexOf("components/head :: assets")).as(theme)
                    .isLessThan(read("templates/themes/" + theme + "/header.html").indexOf("/js/themes/" + theme + ".js"));
        }
        assertThat(read("static/js/article-ai-chat.js"))
                .contains("(hljs.highlightElement || hljs.highlightBlock).call(hljs, block);");
    }
}
