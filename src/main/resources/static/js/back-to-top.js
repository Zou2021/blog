/* 返回顶部按钮（全站唯一一份）：滚过 300px 显示，有弹层开着、回顶途中隐藏；按页面上开着的弹层同步 body.air-modal-open。
   （2026-10-09 前叫 extracted/pinghsu-footer-4.js，从云笺模板的内联脚本抽出来的） */
(function () {
        function getScrollTop() {
            return Math.max(
                window.pageYOffset || 0,
                document.documentElement ? document.documentElement.scrollTop || 0 : 0,
                document.body ? document.body.scrollTop || 0 : 0,
                document.scrollingElement ? document.scrollingElement.scrollTop || 0 : 0
            );
        }

        // 返回顶部：找到真正在滚的那个容器（窄屏下云笺是 body），交给浏览器平滑滚动一次。
        // 以前这里先 smooth 再把 html / body 的 scrollTop 直接赋 0，各页面脚本（留言板 links-3、文章页 post-5 / post-6）
        // 又各自用 requestAnimationFrame 逐帧给 scrollTop 赋值；主题给 html 设了 scroll-behavior: smooth，
        // 每次赋值都被当成一次新的平滑滚动，几套动画互相打断——先蠕动再猛跳，就是「点返回顶部页面抖」。
        function activeScroller() {
            var body = document.body;
            if (body && body.scrollTop > 0 && body.scrollHeight > body.clientHeight) return body;
            return document.scrollingElement || document.documentElement;
        }

        function scrollPageToTop() {
            var scroller = activeScroller();
            var reduceMotion = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
            if (typeof scroller.scrollTo === 'function') {
                scroller.scrollTo({top: 0, behavior: reduceMotion ? 'instant' : 'smooth'});
            } else {
                scroller.scrollTop = 0;
            }
        }
        window.airScrollPageToTop = scrollPageToTop;

        function findButtons() {
            return Array.prototype.slice.call(document.querySelectorAll(
                '#scroll-to-top-btn, #back-to-top, #backToTop, #air-global-back-to-top, .back-to-top'
            ));
        }

        function createButton() {
            var button = document.createElement('button');
            button.type = 'button';
            button.id = 'air-global-back-to-top';
            button.className = 'back-to-top';
            button.setAttribute('aria-label', '返回顶部');
            document.body.appendChild(button);
            return button;
        }

        function isElementVisible(element) {
            var style;
            if (!element || !element.isConnected) return false;
            style = window.getComputedStyle(element);
            if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') {
                return false;
            }
            return !!(element.offsetWidth || element.offsetHeight || element.getClientRects().length);
        }

        // 这些弹层开没开直接看类名 / 节点在不在，不看透明度：它们打开时都是从透明淡入，
        // 弹层一插进来就查的话 opacity 还是 0，会被当成没开（2026-10-03 用户：回复弹窗开着，返回顶部还露在右下角）。
        // AI 助手、各主题的手机抽屉菜单原来不在名单里
        var OPEN_BY_STATE = [
            '.reply-modal',
            '#lightbox',
            '#aiChatWindow.active',
            '.nav-scrim.is-open',
            '#pc-drawer-backdrop.is-open',
            '#home-mini-program-dialog.is-open',
            '#shareImageModal[aria-hidden="false"]',
            '#search-overlay.active',
            '.search-overlay.active',
            '#audit-result-modal.show',
            // 手机上表情包面板是底部抽屉，下面压一层遮罩（电脑上是小浮层，没有遮罩）
            '.comment-sticker-backdrop:not([hidden])'
        ];
        // 上面这些由状态判断的弹层不再交给下面看透明度的通用检查：关的时候它们是淡出，半路查到透明度还没到 0，
        // 会被当成还开着，淡完以后再没有变化可触发重查，返回顶部就一直不回来（首页小程序码、搜索关掉后都是这样）
        var STATE_HOSTS = '.reply-modal, #lightbox, #aiChatWindow, .nav-scrim, #pc-drawer-backdrop, #home-mini-program-dialog, '
            + '#shareImageModal, #search-overlay, .search-overlay, #audit-result-modal, .comment-sticker-backdrop';

        function isDisplayed(element) {
            return !!element && element.isConnected && window.getComputedStyle(element).display !== 'none';
        }

        function hasOpenModal() {
            var openByState = OPEN_BY_STATE.some(function (selector) {
                return Array.prototype.some.call(document.querySelectorAll(selector), isDisplayed);
            });
            if (openByState) return true;
            var selectors = [
                '#lightbox',
                '#shareImageModal',
                '#audit-result-modal.show',
                '#search-overlay.active',
                '.search-overlay.active',
                '.reply-modal',
                '.ui.modal.active',
                '.modal.active',
                '.modal.show',
                '[role="dialog"][open]',
                '[aria-modal="true"]',
                '.swal2-container',
                '.layui-layer',
                '.el-dialog__wrapper'
            ];
            return selectors.some(function (selector) {
                return Array.prototype.some.call(document.querySelectorAll(selector), function (element) {
                    return !element.matches(STATE_HOSTS) && isElementVisible(element);
                });
            });
        }

        function syncModalState() {
            if (!document.body) return false;
            var open = hasOpenModal();
            document.body.classList.toggle('air-modal-open', open);
            return open;
        }

        function initAirBackToTop() {
            var buttons = findButtons();
            if (!buttons.length) {
                buttons = [createButton()];
            }

            // 点了之后在回到顶部的路上一直保持隐藏，不再「隐藏 → 80ms 后又显示 → 过了 300 再隐藏」闪一下
            var returningUntil = 0;

            // 弹窗开没开只会因为 DOM 变化而变，滚动时沿用上次的结果，不用每帧都逐个查一遍
            var modalDirty = true;
            var modalOpen = false;

            function sync() {
                if (modalDirty) {
                    modalOpen = syncModalState();
                    modalDirty = false;
                }
                if (returningUntil && getScrollTop() < 4) returningUntil = 0;
                var visible = getScrollTop() > 300 && !modalOpen && Date.now() > returningUntil;
                buttons.forEach(function (button) {
                    button.classList.toggle('visible', visible);
                });
            }

            buttons.forEach(function (button) {
                if (button.dataset.airBackToTopBound === '1') return;
                button.dataset.airBackToTopBound = '1';
                if (!button.querySelector('.back-top-glyph')) {
                    var glyph = document.createElement('span');
                    glyph.className = 'back-top-glyph';
                    glyph.setAttribute('aria-hidden', 'true');
                    button.replaceChildren(glyph);
                }
                button.addEventListener('click', function (event) {
                    event.preventDefault();
                    returningUntil = Date.now() + 1600;
                    buttons.forEach(function (target) {
                        target.classList.remove('visible');
                    });
                    scrollPageToTop();
                });
            });

            // 滚动事件、整页 DOM 变化都可能一帧来好几次（滚动时阅读进度条每帧改 style、弹幕条进出、计时器每秒改字……），
            // sync 里查弹窗要逐个 getComputedStyle，每次都强制算一遍样式；合并到下一帧只做一次
            var syncQueued = false;
            var MODAL_HOSTS = '#lightbox, #shareImageModal, #audit-result-modal, #search-overlay, .search-overlay, .reply-modal, '
                + '#aiChatWindow, .nav-scrim, #pc-drawer-backdrop, #home-mini-program-dialog, .comment-sticker-backdrop, '
                + '.ui.modal, .modal, [role="dialog"], [aria-modal], .swal2-container, .layui-layer, .el-dialog__wrapper';

            // 弹窗开关只看弹窗元素自己（或 body）的属性变化、弹窗节点的增删；滚动时别处每帧改 class / style
            // （流萤阅读进度条、文章页顶栏状态、弹幕条进出……）不用重查
            function touchesModal(node) {
                return node.nodeType === 1 && (node.matches(MODAL_HOSTS) || !!node.querySelector(MODAL_HOSTS));
            }

            function affectsModal(record) {
                if (record.type === 'attributes') {
                    return record.target === document.body
                        || (record.target.nodeType === 1 && record.target.matches(MODAL_HOSTS));
                }
                return Array.prototype.some.call(record.addedNodes, touchesModal)
                    || Array.prototype.some.call(record.removedNodes, touchesModal);
            }

            // 其余弹层大多带淡入淡出，变化当下查到的可能是半路的透明度：过渡播完再补查一次
            var settleTimer = 0;
            function recheckAfterTransition() {
                window.clearTimeout(settleTimer);
                settleTimer = window.setTimeout(function () {
                    modalDirty = true;
                    queueSync();
                }, 450);
            }

            function queueSync(mutations) {
                // MutationObserver 回调的第一个参数是变化列表；滚动、窗口尺寸变化时是事件对象
                if (Array.isArray(mutations)) {
                    if (!mutations.some(affectsModal)) return;
                    modalDirty = true;
                    recheckAfterTransition();
                }
                if (syncQueued) return;
                syncQueued = true;
                window.requestAnimationFrame(function () {
                    syncQueued = false;
                    sync();
                });
            }

            if (document.documentElement.dataset.airBackToTopScrollBound !== '1') {
                document.documentElement.dataset.airBackToTopScrollBound = '1';
                document.addEventListener('scroll', queueSync, {passive: true});
                window.addEventListener('scroll', queueSync, {passive: true});
                if (document.body) {
                    document.body.addEventListener('scroll', queueSync, {passive: true});
                }
                window.addEventListener('resize', queueSync);
                window.addEventListener('pageshow', function () {
                    modalDirty = true;
                    sync();
                });
                if (window.MutationObserver && document.body) {
                    new MutationObserver(queueSync).observe(document.body, {
                        attributes: true,
                        attributeFilter: ['class', 'style', 'open', 'aria-hidden', 'hidden'],
                        childList: true,
                        subtree: true
                    });
                }
            }

            sync();
        }

        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', initAirBackToTop);
        } else {
            initAirBackToTop();
        }
        window.addEventListener('load', initAirBackToTop);
        setTimeout(initAirBackToTop, 250);
    })();
