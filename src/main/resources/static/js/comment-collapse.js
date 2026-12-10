/* 长留言折叠：超过高度的留言收起，带展开 / 收起按钮。
   （2026-10-09 前叫 extracted/pinghsu-links-13.js，从云笺模板的内联脚本抽出来的） */
(function () {
        function getNaturalHeight(content) {
            var wasCollapsed = content.classList.contains('collapsed');
            var wasExpanded = content.classList.contains('expanded');
            var previousMaxHeight = content.style.maxHeight;

            content.classList.remove('collapsed', 'expanded');
            content.style.maxHeight = 'none';
            var fullHeight = content.scrollHeight;

            content.style.maxHeight = previousMaxHeight;
            if (wasCollapsed) content.classList.add('collapsed');
            if (wasExpanded) content.classList.add('expanded');

            return fullHeight;
        }

        function setupContentToggle(container) {
            var content = container.querySelector('.comment-content');
            if (!content) return;

            var buttonWrap = container.querySelector('.toggle-buttons');
            if (!buttonWrap) {
                buttonWrap = document.createElement('div');
                buttonWrap.className = 'toggle-buttons';
                container.appendChild(buttonWrap);
            }

            var button = buttonWrap.querySelector('.toggle-btn.expand');
            if (buttonWrap.dataset.airManaged !== 'true' || !button) {
                buttonWrap.innerHTML = '';
                button = document.createElement('button');
                button.type = 'button';
                button.className = 'toggle-btn expand hidden';
                button.textContent = '查看完整内容';
                button.setAttribute('aria-expanded', 'false');
                buttonWrap.appendChild(button);
                buttonWrap.dataset.airManaged = 'true';
            }

            function shouldShowContentToggle() {
                var style = getComputedStyle(content);
                var lineHeight = parseFloat(style.lineHeight) || 25.6;
                var paddingY = (parseFloat(style.paddingTop) || 0) + (parseFloat(style.paddingBottom) || 0);
                var collapsedHeight = lineHeight * 4 + paddingY;
                var plainText = (content.innerText || '').replace(/\s+/g, '');
                var lineBreaks = (content.innerText || '').split(/\n/).length - 1;
                var emojiCount = content.querySelectorAll('img[src*="/emoji/"], img.emoji-inline').length;
                var naturalHeight = getNaturalHeight(content);
                var hasRealOverflow = naturalHeight > collapsedHeight + 18;
                var isLongEnough = plainText.length > 220 || lineBreaks >= 6 || emojiCount >= 5;

                if (!hasRealOverflow || !isLongEnough) {
                    return false;
                }

                return true;
            }

            function collapseContent() {
                var previousTransition = content.style.transition;
                content.style.transition = 'none';
                content.classList.remove('expanded');
                content.classList.add('collapsed');
                content.style.maxHeight = '';
                content.offsetHeight;
                content.style.transition = previousTransition;
                button.textContent = '查看完整内容';
                button.setAttribute('aria-expanded', 'false');
            }

            function expandContent() {
                var previousTransition = content.style.transition;
                content.style.transition = 'none';
                content.classList.remove('collapsed');
                content.classList.add('expanded');
                content.style.maxHeight = 'none';
                content.offsetHeight;
                content.style.transition = previousTransition;
                button.textContent = '折叠';
                button.setAttribute('aria-expanded', 'true');
            }

            function releasePointerFocus(event) {
                if (event.detail > 0 && typeof button.blur === 'function') {
                    button.blur();
                }
            }

            function refresh(forceCollapse) {
                var needsToggle = shouldShowContentToggle();

                if (!needsToggle) {
                    container.classList.add('air-no-content-toggle');
                    buttonWrap.dataset.airExpandable = 'false';
                    content.classList.remove('collapsed', 'expanded');
                    content.dataset.airExpandable = 'false';
                    content.style.maxHeight = '';
                    button.classList.add('hidden');
                    button.textContent = '查看完整内容';
                    button.setAttribute('aria-expanded', 'false');
                    return;
                }

                container.classList.remove('air-no-content-toggle');
                buttonWrap.dataset.airExpandable = 'true';
                content.dataset.airExpandable = 'true';
                button.classList.remove('hidden');

                if (!forceCollapse && content.classList.contains('expanded')) {
                    content.classList.remove('collapsed');
                    content.style.maxHeight = 'none';
                    button.setAttribute('aria-expanded', 'true');
                    return;
                }

                if (forceCollapse || !content.classList.contains('expanded')) {
                    collapseContent();
                }
            }

            if (button.dataset.airToggleBound !== 'true') {
                button.dataset.airToggleBound = 'true';
                button.addEventListener('click', function (event) {
                    event.preventDefault();
                    event.stopPropagation();

                    if (content.classList.contains('expanded')) {
                        collapseContent();
                        releasePointerFocus(event);
                        return;
                    }

                    expandContent();
                    releasePointerFocus(event);
                });
            }

            var firstSetup = !container.__airToggleRefresh;
            refresh(firstSetup);
            container.__airToggleRefresh = refresh;
        }

        function normalizeContentToggles(root) {
            var scope = root && root.querySelectorAll ? root : document;
            if (scope.matches && scope.matches('.text')) {
                setupContentToggle(scope);
            }
            scope.querySelectorAll('.text').forEach(setupContentToggle);
        }

        window.refreshCommentContentToggles = function (root) {
            setTimeout(function () {
                normalizeContentToggles(root);
            }, 0);
            setTimeout(function () {
                normalizeContentToggles(root);
            }, 350);
        };

        function boot() {
            setTimeout(normalizeContentToggles, 0);
            setTimeout(normalizeContentToggles, 350);
            setTimeout(normalizeContentToggles, 900);
        }

        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', boot);
        } else {
            boot();
        }

        var resizeTimer;
        window.addEventListener('resize', function () {
            clearTimeout(resizeTimer);
            resizeTimer = setTimeout(function () {
                document.querySelectorAll('.text').forEach(function (container) {
                    if (container.__airToggleRefresh) {
                        container.__airToggleRefresh(false);
                    }
                });
            }, 180);
        });

        // 只在真有留言（.text）加进页面时才重算：以前任何节点增删都算——弹幕条每秒进出、「在一起」计时每秒改字，
        // 每次都把整页留言逐条 getComputedStyle + 量高度，页面停着不动也一直在强制重排
        function addsComment(mutation) {
            for (var i = 0; i < mutation.addedNodes.length; i++) {
                var node = mutation.addedNodes[i];
                if (node.nodeType === 1 && (node.matches('.text') || node.querySelector('.text'))) {
                    return true;
                }
            }
            return false;
        }

        if (window.MutationObserver) {
            var toggleObserver = new MutationObserver(function (mutations) {
                var shouldRefresh = mutations.some(function (mutation) {
                    return mutation.type === 'childList' && addsComment(mutation);
                });
                if (!shouldRefresh) return;
                clearTimeout(resizeTimer);
                resizeTimer = setTimeout(normalizeContentToggles, 120);
            });

            toggleObserver.observe(document.body, {
                childList: true,
                subtree: true
            });
        }
    })();
