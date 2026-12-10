package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-04 用户截图：代码块里每行多出一块背景（深浅色都有），流萤文章页大图里标题下面还有一段摘要；
 * 10-05 接着改：折叠代码块底部的渐隐和「展开全部」条也跟主题的代码块底色走。锁住改法。
 */
class ArticleCodeBlockAndBannerContractTest {

    @Test
    void codeInsidePreHasNoBackgroundOfItsOwn() throws IOException {
        String css = TemplateResources.read("static/css/themes/shared/components.css");
        // pre 里的 code 是行内元素，自己带底色就会每行画一条只盖住有字那段的色带；底座把它写死成 #0f1828，
        // 主题的 --code-bg 不一样时（流萤深浅色）就露出来。透明的那条要写在写死的那条后面才盖得住
        int base = css.indexOf(".code-body, .code-body pre, .code-body pre code, .hljs {");
        int reset = css.indexOf(".code-body pre code, .code-body pre code.hljs {\n    background: transparent !important;");
        assertThat(base).isPositive();
        assertThat(reset).isGreaterThan(base);
        // 纸墨原来自己补的那条一并收进底座
        assertThat(TemplateResources.read("static/css/themes/paper/theme.css"))
                .doesNotContain(".pp-page .code-body pre code { background: transparent !important; }");
    }

    @Test
    void collapsedFadeAndExpandBarFollowTheThemeCodeBackground() throws IOException {
        String css = TemplateResources.read("static/css/themes/shared/components.css");
        // 原来写死藏青 #0f1828，流萤深浅色、纸墨黑夜下代码块底部多出一截偏蓝的；渐隐中段 72% 不透明照旧，颜色换成主题的
        String fade = "background: linear-gradient(180deg, transparent, color-mix(in srgb, var(--code-bg) 72%, transparent) 58%, var(--code-bg) 100%) !important;";
        assertThat(css).contains("    background: var(--code-bg) !important;\n    color: #dbe7f8 !important;",
                fade)
                .doesNotContain("rgba(15, 24, 40, .72) 58%, #0f1828 100%");
        // 不认 color-mix 的旧内核整条失效、渐隐就没了：退回两段的那条要写在后面才盖得住
        int fallback = css.indexOf("@supports not (background: color-mix(in srgb, red 50%, blue)) {\n    .code-wrapper.collapsed .code-body::after,");
        assertThat(fallback).isGreaterThan(css.indexOf(fade));
        // 展开代码按钮保持静止背景，悬停不再变深。
        assertThat(css).doesNotContain("background: var(--code-expand-hover, #121e31) !important;");
        // 各主题的代码背景令牌仍用于正文。
        assertThat(TemplateResources.read("static/css/themes/firefly/theme.css"))
                .contains("--code-expand-hover: #191b25;", "--code-expand-hover: #13151e;");
        // 纸墨黑夜：条的底色交给底座，原来自己钉死成代码底色，悬停不变色（10-06）
        assertThat(TemplateResources.read("static/css/themes/paper/theme.css"))
                .contains("--code-expand-hover: #1d1a16;",
                        ":root[data-blog-theme=\"dark\"] .pp-page .code-expand-bar { border-color: #2c2821 !important; }")
                .doesNotContain(".pp-page .code-expand-bar { background: var(--code-bg) !important;");
        // AI 助手黑夜：代码区（pre）是 #171d26，它的渐隐和展开条原来是浅一档的 #282c34
        assertThat(css).contains("html[data-blog-theme=\"dark\"] .ai-chat-message.ai .code-wrapper.collapsed .code-body::after {\n"
                        + "    background: linear-gradient(to bottom, transparent, #171d26) !important;",
                "html[data-blog-theme=\"dark\"] .ai-chat-message.ai .code-expand-btn {\n    background: #171d26 !important;");
        // 云笺（10-06）：文章代码块的藏青展开条、渐隐和语言标签底色原来也套在 AI 助手上，改回 AI 助手自己那套
        assertThat(TemplateResources.read("static/css/airjournal.css")).contains(
                ".airjournal-article .ai-chat-message-content .code-lang {\n    background: transparent !important;",
                ".airjournal-article .ai-chat-message-content.markdown-body .code-wrapper.collapsed .code-body::after {\n"
                        + "    background: linear-gradient(to bottom, transparent, #282c34) !important;",
                "html[data-blog-theme=\"dark\"] .airjournal-article .ai-chat-message.ai .ai-chat-message-content.markdown-body"
                        + " .code-wrapper .code-expand-btn {\n    background: #171d26 !important;");
    }

    @Test
    void fireflyArticleBannerShowsOnlyTheTitle() throws IOException {
        // 摘要在正文卡片里已有一份，大图里只留标题（标题下的短线也去掉）
        assertThat(TemplateResources.read("templates/themes/firefly/header.html"))
                .doesNotContain("ff-banner-quote", "ff-banner-rule");
        assertThat(TemplateResources.read("templates/themes/firefly/post.html"))
                .contains("banner('post', ${article.articleTitle}, null,");
        assertThat(TemplateResources.read("static/css/themes/firefly/theme.css"))
                .doesNotContain(".ff-banner-quote", ".ff-banner-rule");
    }
}
