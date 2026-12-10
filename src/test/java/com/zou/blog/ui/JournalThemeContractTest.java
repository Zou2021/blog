package com.zou.blog.ui;

import org.junit.jupiter.api.Test;
import java.io.IOException;
import static org.assertj.core.api.Assertions.assertThat;

/** 青简保存本次编辑式UI；原流萤的历史布局契约独立保留。 */
class JournalThemeContractTest {

    @Test
    void mastheadCoverUsesTheProvidedImageWithoutDownloadingItOnPhones() throws IOException {
        String header = TemplateResources.read("templates/themes/journal/header.html");
        // The compact desktop illustration and preload share both URL and breakpoint.
        assertThat(header).contains("th:href=\"${commons.bannerSmall(image)}\" media=\"(min-width: 768px)\"",
                "<source media=\"(min-width: 768px)\" th:srcset=\"${commons.bannerSmall(image)}\"",
                "src=\"data:image/svg+xml,", "kind == 'home' and image != null");
        assertThat(header).doesNotContain("/img/bg3.jpg", "--ff-bg-lg", "--ff-bg-sm");
        assertThat(TemplateResources.read("static/css/themes/journal/theme.css"))
                .contains(".ff-banner-image { display: none; }")
                .doesNotContain("height: 100svh");
    }

    @Test
    void editorialNavigationKeepsAReadableSurfaceWhileScrolling() throws IOException {
        assertThat(TemplateResources.read("templates/themes/journal/header.html"))
                .contains("<header id=\"header\" class=\"ff-nav\">")
                .doesNotContain("? 'is-top'");
        String script = TemplateResources.read("static/js/themes/journal.js");
        assertThat(script).contains("nav.classList.toggle('is-scrolled', y > 8)", "requestAnimationFrame(function ()")
                .doesNotContain("nav.classList.toggle('is-hidden'", "nav.classList.toggle('is-top'");
        String css = TemplateResources.read("static/css/themes/journal/theme.css");
        assertThat(css).contains(".ff-nav { position: fixed;", "background: var(--ff-tile);", "body.ff-page")
                .doesNotContain(".ff-nav.is-top {");
    }

    @Test
    void mastheadCopyIsStaticAndReadingLinksRemainDistinguishable() throws IOException {
        String header = TemplateResources.read("templates/themes/journal/header.html");
        assertThat(header).contains("class=\"ff-banner-sub\"", "th:text=\"${sub}\"").doesNotContain("data-ff-typed");
        assertThat(TemplateResources.read("static/js/themes/journal.js")).doesNotContain("function typed(", "function reserve()");
        String css = TemplateResources.read("static/css/themes/journal/theme.css");
        assertThat(css).contains("--ff-primary: var(--site-primary, #2c665b);",
                ".ff-prose a { color: var(--ff-primary); text-decoration: underline;");
    }

    @Test
    void journalDrawerUsesTheSharedScrollLockAndReturnsFocus() throws IOException {
        String css = TemplateResources.read("static/css/themes/journal/theme.css");
        // One lock manager owns restoration; a second CSS overflow lock can reset mobile scroll.
        assertThat(css).doesNotContain("html:has(body.ff-menu-open)", "body.ff-menu-open { overflow: hidden; }");
        assertThat(TemplateResources.read("static/js/blog-experience.js"))
                .contains("'ff-menu-open'", "PageScrollStability.acquire('theme-navigation')", "PageScrollStability.release(scrollLock)");
        assertThat(TemplateResources.read("static/js/themes/theme-kit.js"))
                .contains("e.key === 'Escape'", "toggle.focus()", "toggle.setAttribute('aria-expanded'");
        assertThat(css).contains(".ff-menu-panel { position: fixed; z-index: 1100;", ".ff-page .nav-scrim { z-index: 1090;");
    }

    @Test
    void postCardSizesMatchTheNewContentGridAndPhoneGutters() throws IOException {
        for (String page : new String[]{"templates/themes/journal/index.html", "templates/themes/journal/page-category.html"}) {
            assertThat(TemplateResources.read(page)).as(page)
                    .contains("th:srcset=\"${commons.coverSrcset(article.articleThumbnail)}\" sizes=\"(max-width: 767px) calc(100vw - 32px), (max-width: 1023px) 45vw, 480px\"",
                            "loading=${stat.index < 2 ? 'eager' : 'lazy'}");
        }
        String css = TemplateResources.read("static/css/themes/journal/theme.css");
        assertThat(css).contains("grid-template-columns: repeat(2, minmax(0, 1fr));",
                "max(16px, env(safe-area-inset-left))", "max(16px, env(safe-area-inset-right))",
                ".ff-post-card.is-featured .ff-post-body { order: -1; }");
    }

    @Test
    void editorialMastheadHasNoPerpetualWavesAndProgressUsesTransforms() throws IOException {
        assertThat(TemplateResources.read("templates/themes/journal/header.html"))
                .doesNotContain("class=\"ff-wave\"", "<use href=\"#ff-wave-path\"");
        String css = TemplateResources.read("static/css/themes/journal/theme.css");
        assertThat(css).doesNotContain("@keyframes ff-wave", ".ff-wave-layers use", "height: 100svh")
                .contains("transform: scaleX(0); transform-origin: left;", "prefers-reduced-motion: reduce");
        assertThat(TemplateResources.read("static/js/themes/journal.js"))
                .contains("bar.style.transform = 'scaleX('", "if (ticking) return;", "requestAnimationFrame(function ()")
                .doesNotContain("bar.style.width");
    }

    @Test
    void remainingOffscreenDecorationsAndTheDanmakuWallPause() throws IOException {
        assertThat(TemplateResources.read("static/js/themes/journal.js"))
                .contains("entry.target.classList.toggle('is-offscreen', !entry.isIntersecting)",
                        "document.addEventListener('visibilitychange', tick)");
        assertThat(TemplateResources.read("static/css/themes/journal/theme.css"))
                .contains(".ff-together.is-offscreen .ff-together-beat", "#footer-weather.is-offscreen", "animation-play-state: paused;");
        String danmaku = TemplateResources.read("static/js/guestbook-danmaku.js");
        assertThat(danmaku).contains("function setWallPaused(paused)", "offscreen = !entries[entries.length - 1].isIntersecting;",
                "setWallPaused(offscreen || scrolling);", "wallState.launchPending = (wallState.launchPending || 0) + 1;");
    }

    @Test
    void journalCategoryBarShowsArrowsOnDesktopAndDropsTheFadeAtTheEnd() throws IOException {
        assertThat(TemplateResources.read("static/js/themes/journal.js"))
                .contains("ff-catbar-arrow", "'(hover: hover) and (pointer: fine)'", "box.classList.toggle('at-end', atEnd)");
        assertThat(TemplateResources.read("static/css/themes/journal/theme.css"))
                .contains(".ff-catbar-scroll.at-end", ".ff-catbar-arrow[hidden] { display: none !important; }", "width: 44px; height: 44px;");
    }

    @Test
    void journalAndFireflyKeepIndependentPageShells() throws IOException {
        String journal = TemplateResources.read("templates/themes/journal/header.html");
        String firefly = TemplateResources.read("templates/themes/firefly/header.html");
        assertThat(journal).contains("/css/themes/journal/theme.css", "/js/themes/journal.js", "/css/site-components.css")
                .doesNotContain("themes/firefly", "data-ff-typed");
        assertThat(journal.indexOf("/css/site-components.css")).isGreaterThan(journal.indexOf("/css/themes/journal/theme.css"));
        assertThat(firefly).contains("/css/themes/firefly/theme.css", "/js/themes/firefly.js", "data-ff-typed", "/css/site-components.css");
        assertThat(firefly.indexOf("/css/site-components.css")).isGreaterThan(firefly.indexOf("/css/themes/firefly/theme.css"));
        assertThat(TemplateResources.read("templates/themes/journal/weather.html")).contains("th:fragment=\"ffWeather\"");
    }

    @Test
    void journalCodeBlocksHaveTheirOwnExpandHoverSurface() throws IOException {
        assertThat(TemplateResources.read("static/css/themes/journal/theme.css"))
                .contains("--code-bg: #17221f;", "--code-text: #e5ece8;", "--code-expand-hover: #23312c;");
    }

    @Test
    void configuredEmailReplacesOnlyTheDuplicateHeroArchiveAction() throws IOException {
        String header = TemplateResources.read("templates/themes/journal/header.html");
        int start = header.indexOf("<div class=\"ff-banner-links\"");
        String hero = header.substring(start, header.indexOf("<figure", start));
        assertThat(hero).contains("mail=${commons.social()['email']}", "th:href=\"${mail}\"", "aria-label=\"邮箱\"",
                "th:unless=\"${mail != null and !#strings.isEmpty(mail)}\"")
                .doesNotContain("<script");
    }

}
