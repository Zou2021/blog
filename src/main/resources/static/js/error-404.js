// 404 页的明暗：和站点一样先看访客手动选过的（localStorage 的 blog-color-theme），没选过跟系统
(function () {
    var theme = null;
    try { theme = window.localStorage.getItem('blog-color-theme'); } catch (e) {}
    if (theme !== 'dark' && theme !== 'light') {
        theme = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
    }
    document.documentElement.setAttribute('data-theme', theme);
    document.documentElement.setAttribute('data-blog-theme', theme);
}());
