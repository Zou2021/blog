package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-01 流萤 PC / 手机流畅度测试（无头 Chrome，手机按 4 倍 CPU 降速）找到的几处卡顿，和文章 AI 助手的 Markdown 渲染问题。
 * 锁住修法，别被改回去。
 */
class SmoothnessAndAiMarkdownContractTest {

    @Test
    void bannerWavesAnimateOnTheirOwnSvgElementsSoTheyStayOnTheCompositor() throws IOException {
        // 原来一张 svg 里四个 <use> 做 transform 动画：SVG 内部元素的动画走不了合成线程，页面不动也每帧重算样式、重排、重绘
        String header = TemplateResources.read("templates/themes/firefly/header.html");
        assertThat(header).contains("<svg class=\"ff-wave\"").doesNotContain("<use href=\"#ff-wave-path\"");
        String css = TemplateResources.read("static/css/themes/firefly/theme.css");
        assertThat(css).contains("@keyframes ff-wave { 0% { transform: translate3d(-25.568%, 0, 0); }")
                .doesNotContain(".ff-wave-layers use");
        // 阅读进度条用 scaleX：width 过渡同样走不了合成线程
        assertThat(css).contains("transform: scaleX(0); transform-origin: 0 50%; transition: transform .12s linear;");
        assertThat(TemplateResources.read("static/js/themes/firefly.js"))
                .contains("bar.style.transform = 'scaleX('").doesNotContain("bar.style.width");
    }


    @Test
    void offscreenDecorationsAndTheDanmakuWallPause() throws IOException {
        assertThat(TemplateResources.read("static/js/themes/firefly.js"))
                .contains("entry.target.classList.toggle('is-offscreen', !entry.isIntersecting)",
                        "visible = entries[entries.length - 1].isIntersecting;");
        assertThat(TemplateResources.read("static/css/themes/firefly/theme.css"))
                .contains(".ff-banner.is-offscreen .ff-wave");
        String danmaku = TemplateResources.read("static/js/guestbook-danmaku.js");
        // 弹幕墙滚出视口暂停；10-02 起和「触屏手指滚动中」合并判断（KeyboardAndRuntimeContractTest）
        assertThat(danmaku).contains("function setWallPaused(paused)", "offscreen = !entries[entries.length - 1].isIntersecting;",
                "setWallPaused(offscreen || scrolling);", "wallState.launchPending = (wallState.launchPending || 0) + 1;");
    }


    @Test
    void pageWideObserversNoLongerRemeasureOnEveryDomChange() throws IOException {
        // 返回顶部：整页 MutationObserver + 滚动事件合并到每帧一次；弹窗开关只在弹窗元素自己变化时重查
        String footer = TemplateResources.read("static/js/back-to-top.js");
        assertThat(footer).contains("new MutationObserver(queueSync)", "window.requestAnimationFrame(function () {",
                "if (!mutations.some(affectsModal)) return;").doesNotContain("new MutationObserver(sync)");
        // 留言折叠：只在真有留言加进来时重算（以前任何节点增删都把整页留言重新量一遍）
        assertThat(TemplateResources.read("static/js/comment-collapse.js"))
                .contains("return mutation.type === 'childList' && addsComment(mutation);");
        // 代码块美化：先全部包好、再统一量、最后统一折叠，不再包一块读一次高度
        String codeBlocks = TemplateResources.read("static/js/article-code-blocks.js");
        assertThat(codeBlocks).contains("block.actualHeight = block.pre.offsetHeight;")
                .doesNotContain("var actualHeight = pre.offsetHeight;");
    }

    @Test
    void themeSkySwitchesColoursUnderTheCoverAndNothingElseRunsMeanwhile() throws IOException {
        String transition = TemplateResources.read("static/js/blog-theme-transition.js");
        // 天空底下一次换好配色、页面动画停住；换色（整页重算）落在天空静止的开头，换完那一帧画好日月才开始动
        assertThat(transition).contains("'html.blog-theme-switching *,html.blog-theme-switching *::before,html.blog-theme-switching *::after{',",
                "'transition:none!important;animation-play-state:paused!important;}'",
                "animations.forEach(function (animation) { animation.pause(); });",
                "window.requestAnimationFrame(startMotion);");
        // 天空播放期间：图表不重画、打字机不打字、弹幕不发新的（每次都要主线程排版提交一帧，合成线程会等它）
        assertThat(TemplateResources.read("static/js/article-mermaid.js"))
                .contains("await themeTransitionSettled();", "const busy = themeRoot.classList.contains('blog-theme-switching');");
        assertThat(TemplateResources.read("static/js/themes/firefly.js"))
                .contains("if (document.documentElement.classList.contains('blog-theme-switching')) { setTimeout(tick, 200); return; }");
        assertThat(TemplateResources.read("static/js/guestbook-danmaku.js"))
                .contains("if (document.documentElement.classList.contains('blog-theme-switching')) {\n                scheduleDanmakuLaunch(screen, token, 300);");
    }

    @Test
    void aiAssistantRendersTablesCjkBoldAndMath() throws IOException {
        String chat = TemplateResources.read("static/js/article-ai-chat.js");
        assertThat(chat).contains("function spaceTables(markdown)", "name: 'cjkStrong'", "marked.use({extensions: [cjkStrong]});",
                "window.MarkdownMath.protect(source)", "renderMath(contentDiv);", "smartypants: false");
        for (String page : new String[]{"templates/components/article.html", "templates/themes/pinghsu/post.html"}) {
            assertThat(TemplateResources.read(page)).as(page).contains("@{/js/markdown-math.js}");
        }
        // 嵌套在有序列表里的无序子项不能也被刷成数字
        for (String css : new String[]{"static/css/themes/shared/components.css", "static/css/extracted/pinghsu-post-head.css"}) {
            assertThat(TemplateResources.read(css)).as(css)
                    .contains(".ai-chat-message-content.markdown-body ol > li {")
                    .doesNotContain(".ai-chat-message-content.markdown-body ol li {");
        }
    }
}
