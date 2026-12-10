package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-02 用 WebKit（Playwright 模拟 iPhone 13）走查流萤时发现的触屏问题。
 */
class TouchDeviceContractTest {

    @Test
    void drawerScrimHasItsOwnClickListener() throws IOException {
        // iPhone 上点没有点击监听的元素不会合成 click，document 上的委托收不到，点抽屉外面关不掉菜单
        // 手机菜单（纸墨 / 星河 / 流萤）都走 theme-kit.js 的 mobileNav
        assertThat(TemplateResources.read("static/js/themes/theme-kit.js"))
                .contains("scrim.addEventListener('click', function () { setOpen(false); });");
        for (String theme : new String[]{"firefly", "paper", "galaxy"}) {
            assertThat(TemplateResources.read("static/js/themes/" + theme + ".js")).as(theme).contains("ThemeKit.mobileNav({");
        }
    }

    @Test
    void touchInputsAreAtLeastSixteenPixelsSoIosDoesNotZoomOnFocus() throws IOException {
        // 五套新主题不加载 blog-responsive.css，要在共享组件样式里再写一遍
        assertThat(TemplateResources.read("static/css/themes/shared/components.css"))
                .contains("@media (hover: none) and (pointer: coarse) {\n"
                        + "    input:not([type=\"checkbox\"]):not([type=\"radio\"]):not([type=\"range\"]):not([type=\"file\"]):not([type=\"hidden\"]),\n"
                        + "    textarea, select, [contenteditable=\"true\"], html .reply-modal #reply-editable {\n"
                        + "        font-size: max(16px, 1em) !important;");
        // 回复弹窗的编辑区本身写了 15px !important，选择器要比它具体
        assertThat(TemplateResources.read("static/css/blog-responsive.css"))
                .contains("[contenteditable=\"true\"],\n    html .reply-modal #reply-editable {");
    }

    @Test
    void qqInputsOpenTheNumericKeyboard() throws IOException {
        for (String path : new String[]{"templates/components/comments.html", "templates/themes/pinghsu/post.html",
                "templates/themes/pinghsu/links.html"}) {
            assertThat(TemplateResources.read(path)).as(path)
                    .contains("name=\"qq\" placeholder=\"QQ\" aria-label=\"QQ 号\" inputmode=\"numeric\" autocomplete=\"off\">");
        }
        for (String path : new String[]{"static/js/comment-core.js"}) {
            assertThat(TemplateResources.read(path)).as(path)
                    .contains("class=\"reply-qq\" style=\"width: 100%;\" inputmode=\"numeric\" autocomplete=\"off\">");
        }
    }
}
