// 格致主题（bento）的页面行为：胶囊导航/底部标签栏里的搜索与明暗按钮转发、封面兜底、顶部胶囊滚动收紧。
// 代码高亮、「在一起」计时等各主题共用的部分在 theme-kit.js（先于本文件加载）。
(function () {
    ThemeKit.onReady(function () {
        // 底部标签栏的搜索：site-header.js 只认 #search-trigger（胶囊导航里那一个）；明暗按钮转发给 #blog-theme-toggle
        ThemeKit.forward('[data-bt-search]', 'search-trigger');
        ThemeKit.forward('[data-bt-theme]', 'blog-theme-toggle');
        // 头条封面加载失败（防盗链、图片被删）就撤掉，露出色块
        ThemeKit.dropBrokenImages('.bt-hero-cover img', function (img) {
            var cover = img.parentNode;
            if (cover && cover.parentNode) cover.parentNode.removeChild(cover);
        });
        // 手机把生活组件收进一块可主动展开的面板，保留阅读起点。
        var life = document.querySelector(".bt-life-panel");
        if (life && window.matchMedia && window.matchMedia("(max-width: 768px)").matches) life.open = false;
        // 顶部胶囊：向下滚动时收紧一点
        ThemeKit.scrollClass(document.querySelector('.bt-topbar'), 'is-scrolled', 24);
    });
})();
