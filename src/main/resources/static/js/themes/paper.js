// 纸墨主题（paper）的页面行为：手机端导航开合、顶栏滚动收细、明暗按钮转发。
// 代码高亮、「在一起」计时、菜单开合等各主题共用的部分在 theme-kit.js（先于本文件加载）。
(function () {
    ThemeKit.onReady(function () {
        // 手机导航：面板下滑、条目依次出现、汉堡图标变 ×（CSS 做动画），下面压一层遮罩；
        // 点遮罩、点菜单外、点条目、按 Esc 都收起，窗口拉宽回到桌面布局时也收起
        var toggle = document.getElementById('pp-nav-toggle');
        if (toggle && document.getElementById('pp-nav')) {
            ThemeKit.mobileNav({
                toggle: toggle, openClass: 'pp-nav-open', firstItem: '#pp-nav a',
                focusBoxes: [toggle.closest('.pp-topbar')], inside: '#pp-nav, #pp-nav-toggle', links: '#pp-nav a',
                breakpoint: 768
            });
        }

        // 顶栏的明暗按钮转发给原来的 #blog-theme-toggle
        ThemeKit.forward('[data-pp-theme]', 'blog-theme-toggle');

        // 顶栏：向下滚动时收细，回到顶部时还原
        ThemeKit.scrollClass(document.querySelector('.pp-topbar'), 'is-scrolled', 24);
    });
})();
