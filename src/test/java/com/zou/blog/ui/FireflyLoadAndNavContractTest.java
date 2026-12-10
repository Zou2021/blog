package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-02 流萤第二轮优化（冷加载实测 + 对照参考站 seasir.top）锁住的几处。
 */
class FireflyLoadAndNavContractTest {

    @Test
    void sharedHeadDoesNotDownloadAnUnusedChineseFont() throws IOException {
        // 主题按需使用本地中英文字体，不为纸墨预载未使用的 WenKai 正文字体。
        String head = TemplateResources.read("templates/components/head.html");
        assertThat(head).doesNotContain("lxgwwenkaiscreen-site-22cb6c14a1.woff2", "/fonts/lxgw-wenkai-screen/lxgwwenkaiscreen.css");
        assertThat(TemplateResources.read("static/css/themes/paper/theme.css")).contains("--pp-serif:", "\"Songti SC\"", "--pp-sans: \"Noto Sans SC\"");
    }

    @Test
    void homePreloadsTheDisplayedOriginalAndInnerPagesKeepTheirResponsiveVariants() throws IOException {
        String header = TemplateResources.read("templates/themes/firefly/header.html");
        assertThat(header).contains("homeCover=${#strings.isEmpty(image)} ? @{/img/bg3.jpg} : ${image}",
                "th:if=\"${kind == 'home'}\" as=\"image\" th:href=\"${homeCover}\"",
                "class=\"ff-banner-photo\" th:src=\"${homeCover}\"",
                "th:if=\"${kind != 'home' and !#strings.isEmpty(image)}\"",
                "<link rel=\"preload\" as=\"image\" th:href=\"${commons.bannerSmall(image)}\" media=\"(max-width: 767px)\" fetchpriority=\"high\">",
                "<link rel=\"preload\" as=\"image\" th:href=\"${commons.banner(image)}\" media=\"(min-width: 768px)\" fetchpriority=\"high\">");
        assertThat(TemplateResources.read("static/css/themes/firefly/theme.css"))
                .contains("@media (max-width: 767px) { .ff-banner-img { background-image: var(--ff-bg-sm, var(--ff-bg-lg)); } }");
    }


    @Test
    void homeNavIsTransparentAtTheTopLikeTheReference() throws IOException {
        assertThat(TemplateResources.read("templates/themes/firefly/header.html"))
                .contains("<header id=\"header\" class=\"ff-nav\" th:classappend=\"${currentPath == '/'} ? 'is-top'\">");
        assertThat(TemplateResources.read("static/js/themes/firefly.js"))
                .contains("if (nav && home) nav.classList.toggle('is-top', y < 8);");
        // 大图是最新文章的封面，深色封面上深色字看不清：透明时文字改白色，大图顶部压淡渐变
        assertThat(TemplateResources.read("static/css/themes/firefly/theme.css"))
                .contains(".ff-nav.is-top {", "background: transparent;", "color: rgba(255, 255, 255, .94);",
                        ".ff-banner.is-home .ff-banner-img::before");
    }


    @Test
    void typewriterReservesTheTallestLineAndLinksAreReadable() throws IOException {
        // 手机上副标题会折行，打字时一会儿一行一会儿两行，标题和按钮跟着上下跳
        assertThat(TemplateResources.read("static/js/themes/firefly.js"))
                .contains("line.className = 'ff-typed-line';", "el.replaceChildren.apply(el, lines);");
        // 正文使用独立链接色；雾蓝主题下浅色用深蓝，夜间沿用浅蓝主色。
        String css = TemplateResources.read("static/css/themes/firefly/theme.css");
        assertThat(css).contains("[data-ff-typed] { display: grid; }", ".ff-typed-line { grid-area: 1 / 1; visibility: hidden; }",
                "--ff-link: #305b88;", "--ff-link: var(--ff-primary);",
                ".ff-prose a { color: var(--ff-link, var(--ff-primary)) !important;");
    }

}
