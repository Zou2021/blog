package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-01 用户反馈：
 * <ul>
 *   <li>「点击返回顶部按钮页面会出现抖动」——footer-4 先平滑滚动再把 html / body 的 scrollTop 直接赋 0，
 *   留言板 links-3、文章页 post-5 / post-6 又各自用 requestAnimationFrame 逐帧给 scrollTop 赋值；主题给 html 设了
 *   scroll-behavior: smooth，每次赋值都变成一次新的平滑滚动，几套动画互相打断（实测先每帧挪 2px、再猛跳）。</li>
 *   <li>「手机上点两次站名白屏」——在首页再点站名是对同一地址再导航，iPhone 微信（WebKit）叠上跨页过渡会卡白屏。</li>
 * </ul>
 */
class BackToTopAndSamePageLinkContractTest {

    @Test
    void backToTopIsOneNativeSmoothScrollOwnedByTheFooterScript() throws IOException {
        String footer = TemplateResources.read("static/js/back-to-top.js");
        assertThat(footer).contains("function activeScroller()",
                "scroller.scrollTo({top: 0, behavior: reduceMotion ? 'instant' : 'smooth'});",
                "window.airScrollPageToTop = scrollPageToTop;");
        assertThat(footer).as("点击后不能再把 scrollTop 直接赋 0，和平滑滚动打架")
                .doesNotContain("document.body.scrollTop = 0;");

        // 页面自己的脚本不再逐帧给 scrollTop 赋值，也不再另绑点击。
        // 留言板原来的 links-3 只剩一个和 footer-4 重复的显隐监听（还不管弹窗），2026-10-01 整个删掉
        assertThat(TemplateResources.read("templates/components/comments.html")).doesNotContain("pinghsu-links-3.js");
        assertThat(TemplateResources.read("templates/themes/pinghsu/links.html")).doesNotContain("pinghsu-links-3.js");
        assertThat(TemplateResources.read("static/js/article-reading-progress.js"))
                .doesNotContain("scrollButton.onclick", "requestAnimationFrame(animate)");
        assertThat(TemplateResources.read("static/js/archive-years.js"))
                .doesNotContain("scrollButton.onclick");
        String post6 = TemplateResources.read("static/js/article-mobile-header.js");
        assertThat(post6).contains("window.airScrollPageToTop();").doesNotContain("requestAnimationFrame(animate)");
    }

    @Test
    void linksToTheCurrentPageScrollUpInsteadOfReloading() throws IOException {
        String navigation = TemplateResources.read("static/js/site-navigation.js");
        assertThat(navigation).contains("if(same)", "win.airScrollPageToTop()", "emit('same-page')");
        assertThat(TemplateResources.read("static/js/themes/nav-progress.js"))
                .doesNotContain("event.preventDefault()", "location.assign");
        assertThat(TemplateResources.read("templates/components/head.html")).contains("/js/site-navigation.js");
    }
}
