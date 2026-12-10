package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 页内跳转的滚动动画，以及「谁是滚动容器」这件事。
 *
 * <p>窄屏下 .airjournal-page 的 overflow-x: clip 会让 body 变成自己的滚动容器，
 * 此时 html 滚不动：声明在 html 上的 scroll-behavior 管不到 body，锚点退回瞬间跳；
 * window.scrollTo 和 documentElement.scrollTop 也全都是空操作。宽屏下则相反。</p>
 *
 * <p>所以两条约束：动画交给 CSS，两个可能的滚动容器都要声明；JS 要滚动时，
 * 必须先认出实际能滚的那个，不能假定是 window。</p>
 */
class SmoothAnchorScrollContractTest {

    @Test
    void bothCandidateScrollersDeclareSmoothBehaviour() throws IOException {
        String css = TemplateResources.read("static/css/airjournal.css");

        assertTrue(css.contains("html {\n    background: var(--air-bg);\n    scroll-behavior: smooth;\n}"),
                "html 是宽屏下的滚动容器");
        // 只声明在 html 上不够：窄屏下滚的是 body，它拿不到这条声明
        assertTrue(css.matches("(?s).*body \\{.*?scroll-behavior: smooth;.*"),
                "body 是窄屏下的滚动容器，同样要声明");
    }

    @Test
    void inPageAnchorsAreLeftToTheBrowser() throws IOException {
        String js = TemplateResources.read("static/js/blog-responsive.js");

        // 原生锚点会自己找到正确的滚动容器，并读取 scroll-margin-top。
        // 用 JS 接管反而要把这两件事重做一遍，且极易滚错容器。
        assertFalse(js.contains("bindSmoothAnchors"), "锚点跳转应交给浏览器原生行为");
        assertFalse(js.contains("BlogSmoothAnchor"), "不应存在第二套锚点滚动实现");
    }

    @Test
    void commentLocateResolvesTheScrollerThatCanActuallyScroll() throws IOException {
        String js = TemplateResources.read("static/js/comment-submit-navigation.js");

        assertTrue(js.contains("function documentScroller()"), "应在运行时判定滚动容器");
        assertTrue(js.contains("root.scrollHeight > root.clientHeight + 1"),
                "判定依据是实际能不能滚，不是写死 html");
        // body 自己当滚动容器时若仍走 window.scrollTo，滚的是滚不动的 html
        assertFalse(js.contains("return scroller === document.body\n"
                        + "            || scroller === document.documentElement"),
                "body 当滚动容器时不能再走 window.scrollTo");

        // body.scrollTo() 在 Chrome 里被当成视口滚动，视口滚不动时静默失败，
        // 不抛异常——所以 try/catch 兜不住，必须显式改用 scrollTop 赋值
        assertTrue(js.contains("if (scroller === document.body) {"),
                "body 滚动容器要单独用 scrollTop 赋值");
    }

    @Test
    void commentJumpTargetKeepsItsDeclaredLandingSpot() throws IOException {
        String post = TemplateResources.read("templates/themes/pinghsu/post.html");

        assertTrue(post.contains("href=\"#comment-form\""), "评论数应指向评论区");
        assertTrue(post.contains("scroll-margin-top: 96px"),
                "落点声明保留，原生锚点会读它，直达链接也仍然生效");
    }

    @Test
    void theCommentLandingOffsetIsNotGatedBehindAViewportWidth() throws IOException {
        String css = TemplateResources.read("static/css/airjournal.css");

        // 落点要避开的是 sticky 顶栏，这跟视口有多宽没关系。原来只声明在
        // pinghsu-post-2.css 的 @media (min-width: 1320px) 里，窄屏跳过去
        // 会被 66px 高的顶栏压住前一截。
        assertTrue(css.contains("body.airjournal-article #comment-form {\n"
                        + "    scroll-margin-top: 96px;\n"
                        + "}"),
                "文章页评论区的落点必须全局声明");
    }
}
