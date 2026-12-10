/* 天气小组件延迟加载。
 * 页面渲染时天气只是占位（IndexController#addWeatherPlaceholder）：IP 定位 + 天气接口对新访客要 0.2~0.7 秒，
 * 以前首页、文章、友链、归档、分类、标签页都同步等它（2026-09-25 日志：低峰时段页面 p50 的大头就是它）。
 * 这里在页面加载后请求 /weather/fragment，把首页卡片与页脚组件的内容换成访客所在地的天气。
 * 响应带 private, max-age=600，同一访客 10 分钟内换页不再请求；爬虫不跑脚本，也就不再消耗定位接口额度。 */
(function () {
    var PARTS = {home: 'home-weather', footer: 'footer-weather'};

    function swap(part, doc) {
        var target = document.getElementById(PARTS[part]);
        var source = doc.querySelector('[data-weather-part="' + part + '"]');
        if (target && source) {
            target.innerHTML = source.innerHTML;
        }
    }

    function loadWeather() {
        if (!document.getElementById(PARTS.home) && !document.getElementById(PARTS.footer)) return;
        if (typeof window.fetch !== 'function' || typeof window.DOMParser !== 'function') return;
        // 片段按主题渲染（流萤有自己的一份），浏览器又会私有缓存 10 分钟：地址带上主题，换主题后不会拿到别的主题的缓存。
        // 参数名不能用 theme——那是预览参数，会写预览 Cookie。
        var themeMeta = document.querySelector('meta[name="blog-theme"]');
        var theme = themeMeta && themeMeta.getAttribute('content');
        var version = theme === 'firefly' ? '4' : '2';
        fetch('/weather/fragment' + (theme ? '?t=' + encodeURIComponent(theme) + '&v=' + version : '?v=' + version), {credentials: 'same-origin', headers: {Accept: 'text/html'}})
            .then(function (response) {
                if (!response.ok) throw new Error('HTTP ' + response.status);
                return response.text();
            })
            .then(function (html) {
                var doc = new DOMParser().parseFromString(html, 'text/html');
                swap('home', doc);
                swap('footer', doc);
                document.dispatchEvent(new CustomEvent('blog:weather-loaded'));
            })
            .catch(function (error) {
                // 取不到就留着占位（"获取中"），不打扰读者
                console.warn('[BlogWeather] fragment unavailable', error);
            });
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', loadWeather, {once: true});
    } else {
        loadWeather();
    }
})();
