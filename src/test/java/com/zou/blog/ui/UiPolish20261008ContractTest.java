package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-08 流萤界面巡检后用户确认要做的几项，锁住别被改回去。
 */
class UiPolish20261008ContractTest {

    @Test
    void phoneFloatingButtonsTuckAwayWhileReadingDown() throws IOException {
        String js = TemplateResources.read("static/js/blog-music-player.js");
        assertThat(js).contains("floats-tucked", "(max-width: 767px)", ".blog-music.is-open",
                "#emoji-panel.active", ".comment-sticker-trigger[aria-expanded=\\\"true\\\"]");
        // 位移用 Web Animations 的 translate，不能在 CSS 里给这几个按钮另写 transition（会盖掉它们自己的显隐动画）
        assertThat(js).contains("el.animate(", "translate: away");
        String css = TemplateResources.read("static/css/blog-music-player.css");
        assertThat(css).contains("html.floats-tucked .blog-music", "pointer-events: none;")
                .doesNotContain("transition: translate");
    }

    @Test
    void musicBubbleShowsANoteUntilTheCoverHasLoaded() throws IOException {
        String js = TemplateResources.read("static/js/blog-music-player.js");
        assertThat(js).contains("revealCover(el.bubble)", "img.classList.add(\"is-loaded\")");
        assertThat(TemplateResources.read("static/css/blog-music-player.css"))
                .contains(".blog-music-bubble img.is-loaded");
    }

    @Test
    void rewardButtonsUseTheBrandMarksInsteadOfDots() throws IOException {
        for (String tpl : new String[]{"templates/components/article.html", "templates/themes/pinghsu/post.html"}) {
            assertThat(TemplateResources.read(tpl)).as(tpl)
                    .contains("<svg class=\"post-reward-icon\"").doesNotContain("post-reward-dot");
        }
    }

    @Test
    void readingNavCardsCarryTheArticleCover() throws IOException {
        assertThat(TemplateResources.read("templates/components/article.html"))
                .contains("class=\"post-reading-nav-thumb\"", "commons.coverSrcset(previousArticle.articleThumbnail)",
                        "commons.coverSrcset(nextArticle.articleThumbnail)", "loading=\"lazy\"");
    }

    @Test
    void fireflyCategoryBarShowsArrowsOnDesktopAndDropsTheFadeAtTheEnd() throws IOException {
        assertThat(TemplateResources.read("static/js/themes/firefly.js"))
                .contains("ff-catbar-arrow", "'(hover: hover) and (pointer: fine)'", "box.classList.toggle('at-end', atEnd)");
        assertThat(TemplateResources.read("static/css/themes/firefly/theme.css"))
                .contains(".ff-catbar-scroll.at-end", ".ff-catbar-arrow[hidden] { display: none; }");
    }

    @Test
    void searchOverlaySuggestsTagsAndRecentPostsAndEmptySearchIsNotANoResult() throws IOException {
        assertThat(TemplateResources.read("templates/components/chrome.html"))
                .contains("class=\"search-suggest\"", "ff.recent", "st.index < 10");
        // 所有主题共用搜索，长标题不能撑宽弹层，低屏幕高度下整个对话框仍可滚动。
        assertThat(TemplateResources.read("static/css/site-components.css"))
                .contains(".search-suggest { display: grid; grid-template-columns: minmax(0, 1fr);",
                        ".search-suggest-posts { margin: 0; padding: 0; list-style: none; display: grid; grid-template-columns: minmax(0, 1fr);",
                        "max-height: calc(100dvh - min(14vh, 112px) - 24px)", "overflow-y: auto;", "overscroll-behavior: contain;", "-webkit-line-clamp: 2;");
        String page = TemplateResources.read("templates/themes/firefly/page-category.html");
        assertThat(page).contains("${#strings.isEmpty(keywords)} ? '搜索'").doesNotContain("blog-search-refine");
        assertThat(TemplateResources.read("templates/components/chrome.html"))
                .contains("id=\"search-input-field\"", "id=\"search-submit-btn\"");
    }

    @Test
    void emojiCellsKeepAPlaceholderUntilTheirImageArrives() throws IOException {
        assertThat(TemplateResources.read("static/css/comment-photo.css"))
                .contains(".emoji-item:has(img:not(.is-loaded))", ".emoji-item img:not(.is-loaded)");
        assertThat(TemplateResources.read("static/js/comment-emoji-recent.js"))
                .contains("document.addEventListener('load', mark, true)", "window.addEventListener('load', sweep)");
    }

    @Test
    void pendingMermaidDiagramsShowASkeleton() throws IOException {
        assertThat(TemplateResources.read("static/css/article-mermaid.css"))
                .contains(".article-mermaid-stage:not(:has(svg))", "@keyframes article-mermaid-shimmer");
    }

    @Test
    void aiAssistantCopyHasNoFillerAndOnlyDesktopsMentionEnter() throws IOException {
        for (String tpl : new String[]{"templates/components/article.html", "templates/themes/pinghsu/post.html"}) {
            assertThat(TemplateResources.read(tpl)).as(tpl)
                    .doesNotContain("你真正关心的内容").doesNotContain("placeholder=\"输入问题，Enter 发送\"")
                    .contains("placeholder=\"输入问题\"");
        }
        assertThat(TemplateResources.read("static/js/article-ai-chat.js"))
                .contains("'(hover: hover) and (pointer: fine)'", "'输入问题，Enter 发送'");
    }

    @Test
    void unavailableWeatherIsANeutralIllustrationNotARedAlert() throws IOException {
        assertThat(TemplateResources.read("templates/themes/firefly/weather.html"))
                .contains("/images/weather/ff/unknown.svg").doesNotContain("fill: #ef4444");
        assertThat(TemplateResources.read("static/images/weather/ff/unknown.svg")).startsWith("<svg");
    }
}
