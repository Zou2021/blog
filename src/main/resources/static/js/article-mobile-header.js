/* 手机文章页：向下滚动收起顶栏、向上滚动出现；点返回顶部时顶栏保持显示。
   （2026-10-09 前叫 extracted/pinghsu-post-6.js，从云笺模板的内联脚本抽出来的） */
document.addEventListener('DOMContentLoaded', function () {
        var scrollButton = document.getElementById('scroll-to-top-btn');
        var header = document.getElementById('header');
        if (!scrollButton || !header) return;

        var mobileQuery = window.matchMedia ? window.matchMedia('(max-width: 768px)') : null;
        var reduceMotionQuery = window.matchMedia ? window.matchMedia('(prefers-reduced-motion: reduce)') : null;
        var mobileMenu = document.querySelector('.navbar-mobile-menu');
        var lastScrollTop = getScrollTop();
        var isReturning = false;
        var ticking = false;

        function isMobileArticle() {
            return mobileQuery ? mobileQuery.matches : window.innerWidth <= 768;
        }

        function getScrollTop() {
            return Math.max(
                window.pageYOffset || 0,
                document.documentElement ? document.documentElement.scrollTop || 0 : 0,
                document.body ? document.body.scrollTop || 0 : 0,
                document.scrollingElement ? document.scrollingElement.scrollTop || 0 : 0
            );
        }

        // The shared modal observer in back-to-top.js already tracks changes to dialogs.
        // Read its state here instead of scanning the whole article on every scroll frame.
        function hasOpenOverlay() {
            return document.body.classList.contains('air-modal-open')
                || document.body.classList.contains('air-page-scroll-locked')
                || (mobileMenu && mobileMenu.classList.contains('is-open'));
        }

        header.classList.add('air-article-mobile-bound');
        function setHeaderHidden(hidden) {
            if (!isMobileArticle()) {
                header.classList.remove('air-article-mobile-hidden');
                header.classList.remove('air-article-mobile-visible');
                return;
            }

            header.classList.toggle('air-article-mobile-hidden', hidden);
            header.classList.toggle('air-article-mobile-visible', !hidden);
        }

        function syncHeader(scrollTop) {
            if (!isMobileArticle()) {
                setHeaderHidden(false);
                lastScrollTop = scrollTop;
                return;
            }

            if (isReturning || scrollTop <= 6 || hasOpenOverlay()) {
                setHeaderHidden(false);
            } else if (scrollTop > lastScrollTop + 6 && scrollTop > 90) {
                setHeaderHidden(true);
            } else if (scrollTop < lastScrollTop - 6) {
                setHeaderHidden(false);
            }

            lastScrollTop = scrollTop;
        }

        function requestSync() {
            if (ticking) return;
            ticking = true;
            requestAnimationFrame(function () {
                ticking = false;
                var scrollTop = getScrollTop();
                if (isReturning && scrollTop < 4) finishReturn();
                syncHeader(scrollTop);
            });
        }

        function setScrollTop(value) {
            var scroller = document.scrollingElement || document.documentElement || document.body;
            if (scroller) scroller.scrollTop = value;
            if (document.documentElement) document.documentElement.scrollTop = value;
            if (document.body) document.body.scrollTop = value;
        }

        // 回到顶部交给浏览器平滑滚动一次（footer-4 的 airScrollPageToTop 会找对滚动容器）。原来这里逐帧给 scrollTop 赋值，
        // 主题的 scroll-behavior: smooth 把每次赋值都变成一次新的平滑滚动，越滚越慢再猛跳，页面看着在抖。
        // 回程中顶栏保持显示（isReturning），到顶或 1.6 秒后收尾
        var returnTimer = 0;

        function finishReturn() {
            window.clearTimeout(returnTimer);
            if (!isReturning) return;
            isReturning = false;
            scrollButton.classList.remove('is-returning');
            scrollButton.classList.remove('visible');
            syncHeader(getScrollTop());
        }

        function animateToTop() {
            var start = getScrollTop();
            var reduceMotion = reduceMotionQuery && reduceMotionQuery.matches;

            setHeaderHidden(false);
            if (reduceMotion || start <= 0) {
                setScrollTop(0);
                scrollButton.classList.remove('is-returning');
                scrollButton.classList.remove('visible');
                syncHeader(0);
                return;
            }

            isReturning = true;
            scrollButton.classList.add('is-returning');
            if (typeof window.airScrollPageToTop === 'function') {
                window.airScrollPageToTop();
            } else {
                var scroller = document.body && document.body.scrollTop > 0 ? document.body : (document.scrollingElement || document.documentElement);
                scroller.scrollTo({top: 0, behavior: 'smooth'});
            }
            window.clearTimeout(returnTimer);
            returnTimer = window.setTimeout(finishReturn, 1600);
        }

        function handleArticleScroll() {
            if (isMobileArticle()) requestSync();
        }

        document.addEventListener('scroll', handleArticleScroll, {passive: true});
        window.addEventListener('scroll', handleArticleScroll, {passive: true});
        if (document.body) {
            document.body.addEventListener('scroll', handleArticleScroll, {passive: true});
        }
        window.addEventListener('resize', requestSync);

        if (mobileQuery) {
            if (typeof mobileQuery.addEventListener === 'function') {
                mobileQuery.addEventListener('change', requestSync);
            } else if (typeof mobileQuery.addListener === 'function') {
                mobileQuery.addListener(requestSync);
            }
        }

        scrollButton.addEventListener('click', function (event) {
            if (!isMobileArticle()) return;
            event.preventDefault();
            event.stopImmediatePropagation();
            animateToTop();
        }, true);

        syncHeader(lastScrollTop);
    });
