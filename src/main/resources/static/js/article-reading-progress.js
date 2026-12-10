/* 文章目录卡片上的「已读 N%」。
   （2026-10-09 前叫 extracted/pinghsu-post-5.js，从云笺模板的内联脚本抽出来的） */
document.addEventListener('DOMContentLoaded', function () {
        // 目录卡片上的「已读 N%」。返回顶部按钮的显隐、点击都由 back-to-top.js 统一处理
        // （原来这里也按 300px 切换按钮，弹窗开着、回顶途中都会被它重新点亮）
        var readingProgressValue = document.getElementById('post-toc-progress-value');
        if (!readingProgressValue) return;

        // 缓存页面/视口高度：scrollHeight 是强制同步布局读取，放在滚动回调里会让每次
        // 滚动事件都触发一次回流。这里只在 resize / 内容变化时重新测量。
        var cachedMaximumScroll = 0;
        var progressTicking = false;
        var lastRenderedPercentage = -1;

        function measureScrollExtent() {
            var root = document.documentElement;
            var body = document.body;
            var pageHeight = Math.max(root.scrollHeight, body ? body.scrollHeight : 0);
            var viewportHeight = window.innerHeight || root.clientHeight || 0;
            cachedMaximumScroll = Math.max(pageHeight - viewportHeight, 0);
        }

        function updateReadingProgress() {
            var root = document.documentElement;
            var body = document.body;
            var scrollTop = root.scrollTop || (body ? body.scrollTop : 0) || 0;
            var percentage = cachedMaximumScroll === 0
                ? 100
                : Math.round(Math.min(Math.max(scrollTop / cachedMaximumScroll, 0), 1) * 100);
            // 百分比没变就不碰 DOM，滚动时绝大多数帧都会命中这里
            if (percentage === lastRenderedPercentage) return;
            lastRenderedPercentage = percentage;
            readingProgressValue.textContent = percentage + '%';
        }

        function remeasureAndUpdate() {
            measureScrollExtent();
            lastRenderedPercentage = -1;
            updateReadingProgress();
        }

        function applyScrollState() {
            updateReadingProgress();
        }

        // 合帧：一次滚动可能派发几十个事件，但每帧只需要更新一次
        function handleScroll() {
            if (progressTicking) return;
            progressTicking = true;
            window.requestAnimationFrame(function () {
                progressTicking = false;
                applyScrollState();
            });
        }

        document.addEventListener('scroll', handleScroll, {passive: true});
        window.addEventListener('resize', remeasureAndUpdate);
        if ('ResizeObserver' in window && document.body) {
            // 图片、代码块、评论异步加载都会改变文档高度，重新测量而不是每次滚动去读。
            // 回调里只测量不写 DOM，写操作交给 handleScroll 的下一帧，
            // 避免同步改动再次触发观察者（ResizeObserver loop 告警）。
            new ResizeObserver(function () {
                measureScrollExtent();
                lastRenderedPercentage = -1;
                handleScroll();
            }).observe(document.body);
        }
        remeasureAndUpdate();
        applyScrollState();

    });
