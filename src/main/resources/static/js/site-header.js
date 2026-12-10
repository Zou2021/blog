/* 站点顶栏：初始明暗、明暗切换按钮、手机菜单、搜索浮层（Spotlight）。
   （2026-10-09 前叫 extracted/pinghsu-header-1.js，从云笺模板的内联脚本抽出来的） */
(function applyInitialBlogTheme() {
            const storageKey = 'blog-color-theme';
            let theme = null;

            try {
                theme = window.localStorage.getItem(storageKey);
            } catch (ignored) {
                theme = null;
            }

            if (theme !== 'light' && theme !== 'dark') {
                theme = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches
                    ? 'dark'
                    : 'light';
            }

            document.documentElement.setAttribute('data-blog-theme', theme);
        })();

        function initBlogThemeToggleLegacy() {
            const storageKey = 'blog-color-theme';
            const toggle = document.getElementById('blog-theme-toggle');
            if (!toggle || toggle.blogThemeInitialized) return;
            toggle.blogThemeInitialized = true;

            const themeRoot = document.documentElement;
            const desktopMotionQuery = window.matchMedia
                ? window.matchMedia('(min-width: 1025px) and (hover: hover) and (pointer: fine)')
                : null;
            const reducedMotionQuery = window.matchMedia
                ? window.matchMedia('(prefers-reduced-motion: reduce)')
                : null;
            let transitionInProgress = false;
            let fallbackTimer = null;

            function renderToggle() {
                const isDark = themeRoot.getAttribute('data-blog-theme') === 'dark';
                const actionLabel = isDark ? '切换到白天模式' : '切换到黑夜模式';

                document.querySelectorAll('.blog-theme-toggle').forEach(function (control) {
                    const icon = control.querySelector('.blog-theme-toggle-icon');
                    const text = control.querySelector('.blog-theme-toggle-text');
                    control.setAttribute('aria-label', actionLabel);
                    control.setAttribute('title', actionLabel);
                    control.setAttribute('aria-pressed', String(isDark));
                    if (icon) {
                        icon.className = 'fa ' + (isDark ? 'fa-sun-o' : 'fa-moon-o')
                            + ' blog-theme-toggle-icon';
                    }
                    if (text) text.textContent = isDark ? '白天' : '黑夜';
                });
            }

            function commitTheme(nextTheme) {
                themeRoot.setAttribute('data-blog-theme', nextTheme);
                try {
                    window.localStorage.setItem(storageKey, nextTheme);
                } catch (ignored) {
                    // 存储不可用时仍允许当前页面切换主题。
                }
                renderToggle();
            }

            function shouldAnimateThemeChange() {
                return desktopMotionQuery && desktopMotionQuery.matches
                    && !(reducedMotionQuery && reducedMotionQuery.matches);
            }

            function setTransitionOrigin(event) {
                const rect = toggle.getBoundingClientRect();
                const fromKeyboard = !event || event.detail === 0;
                const x = fromKeyboard ? rect.left + rect.width / 2 : event.clientX;
                const y = fromKeyboard ? rect.top + rect.height / 2 : event.clientY;
                const radius = Math.hypot(
                    Math.max(x, window.innerWidth - x),
                    Math.max(y, window.innerHeight - y)
                );

                themeRoot.style.setProperty('--blog-theme-transition-x', x + 'px');
                themeRoot.style.setProperty('--blog-theme-transition-y', y + 'px');
                themeRoot.style.setProperty('--blog-theme-transition-radius', radius + 'px');
            }

            function finishThemeTransition(nextTheme) {
                transitionInProgress = false;
                toggle.removeAttribute('aria-busy');
                themeRoot.classList.remove(
                    'blog-theme-transition',
                    'blog-theme-transition-fallback',
                    'blog-theme-to-' + nextTheme
                );
                themeRoot.style.removeProperty('--blog-theme-transition-x');
                themeRoot.style.removeProperty('--blog-theme-transition-y');
                themeRoot.style.removeProperty('--blog-theme-transition-radius');
            }

            toggle.addEventListener('click', function (event) {
                if (transitionInProgress) return;

                const currentTheme = themeRoot.getAttribute('data-blog-theme');
                const nextTheme = currentTheme === 'dark' ? 'light' : 'dark';

                if (!shouldAnimateThemeChange()) {
                    commitTheme(nextTheme);
                    return;
                }

                transitionInProgress = true;
                toggle.setAttribute('aria-busy', 'true');
                setTransitionOrigin(event);

                if (typeof document.startViewTransition === 'function') {
                    themeRoot.classList.add('blog-theme-transition', 'blog-theme-to-' + nextTheme);

                    try {
                        const transition = document.startViewTransition(function () {
                            commitTheme(nextTheme);
                        });
                        transition.finished.then(
                            function () { finishThemeTransition(nextTheme); },
                            function () { finishThemeTransition(nextTheme); }
                        );
                        return;
                    } catch (ignored) {
                        themeRoot.classList.remove('blog-theme-transition', 'blog-theme-to-' + nextTheme);
                    }
                }

                commitTheme(nextTheme);
                void themeRoot.offsetWidth;
                themeRoot.classList.add('blog-theme-transition-fallback', 'blog-theme-to-' + nextTheme);
                window.clearTimeout(fallbackTimer);
                fallbackTimer = window.setTimeout(function () {
                    finishThemeTransition(nextTheme);
                }, 460);
            });

            renderToggle();
        }

        // 初始化移动菜单状态
        function initMobileMenu() {
            const mobileMenu = document.querySelector('.navbar-mobile-menu');
            if (mobileMenu) {
                const menuList = mobileMenu.querySelector('ul');
                mobileMenu.classList.remove('is-open');
                mobileMenu.setAttribute('aria-expanded', 'false');
                menuList.style.overflow = 'hidden';
                menuList.style.clip = 'rect(1px,1px,1px,1px)';
                menuList.style.transform = 'translate(120px,0)';
            }
        }

        // 关闭移动菜单
        function closeMobileMenu() {
            const mobileMenu = document.querySelector('.navbar-mobile-menu');
            if (!mobileMenu) return;
            const iconMenu = mobileMenu.querySelector('.icon-menu');
            const menuList = mobileMenu.querySelector('ul');
            if (!iconMenu || !menuList) return;

            if (iconMenu.classList.contains('cross')) {
                iconMenu.classList.remove('cross');
                mobileMenu.classList.remove('is-open');
                mobileMenu.setAttribute('aria-expanded', 'false');
                menuList.style.overflow = 'hidden';
                menuList.style.clip = 'rect(1px,1px,1px,1px)';
                menuList.style.transform = 'translate(120px,0)';
            }
        }

        function toggleMobileMenu(event) {
            if (event) {
                event.stopPropagation();
            }

            const mobileMenu = document.querySelector('.navbar-mobile-menu');
            if (!mobileMenu) return;
            const iconMenu = mobileMenu.querySelector('.icon-menu');
            const menuList = mobileMenu.querySelector('ul');
            if (!iconMenu || !menuList) return;

            iconMenu.classList.toggle('cross');

            if (iconMenu.classList.contains('cross')) {
                mobileMenu.classList.add('is-open');
                mobileMenu.setAttribute('aria-expanded', 'true');
                menuList.style.overflow = 'inherit';
                menuList.style.clip = 'inherit';
                menuList.style.transform = 'translateX(0) translateY(0) translateZ(0)';
            } else {
                mobileMenu.classList.remove('is-open');
                mobileMenu.setAttribute('aria-expanded', 'false');
                menuList.style.overflow = 'hidden';
                menuList.style.clip = 'rect(1px,1px,1px,1px)';
                menuList.style.transform = 'translate(120px,0)';
            }
        }

        // 页面加载完成后初始化
        document.addEventListener('DOMContentLoaded', function () {
            initMobileMenu();
            document.addEventListener('blog:navigation-recover',closeMobileMenu);
            document.addEventListener('blog:navigation-same-page',closeMobileMenu);
            if (typeof window.initBlogThemeCelestialToggle === 'function') {
                window.initBlogThemeCelestialToggle();
            } else {
                initBlogThemeToggleLegacy();
            }

            document.addEventListener('click', function (event) {
                const mobileMenu = document.querySelector('.navbar-mobile-menu');
                if (!mobileMenu) return;
                const iconMenu = mobileMenu.querySelector('.icon-menu');
                if (!iconMenu) return;

                if (iconMenu.classList.contains('cross')) {
                    if (!mobileMenu.contains(event.target)) {
                        closeMobileMenu();
                    }
                }
            });

            initSpotlightSearch();
        });

        // ===== Spotlight Search =====
        function initSpotlightSearch() {
            const overlay = document.getElementById('search-overlay');
            const trigger = document.getElementById('search-trigger');
            const input = document.getElementById('search-input-field');
            const clearBtn = document.getElementById('search-clear-btn');
            const submitBtn = document.getElementById('search-submit-btn');
            const closeBtn = overlay && overlay.querySelector('[data-search-close]');
            let searchScrollLock = null;
            let searchPagePosition = null;
            let searchReturnTarget = null;

            if (!overlay || !trigger || !input) return;
            // Transformed or filtered theme headers create a containing block for fixed dialogs.
            // Keep the same node/IDs, but let the viewport own the search dialog's geometry.
            if (overlay.parentElement !== document.body) document.body.appendChild(overlay);

            const viewport = overlay.classList.contains('search-overlay-compact') && window.visualViewport;
            function fitSearchViewport() {
                overlay.style.setProperty('--search-visible-height', viewport.height + 'px');
                overlay.style.setProperty('--search-visible-top', viewport.offsetTop + 'px');
            }

            // 打开搜索
            function usableFocusTarget(element) {
                return element && element !== document.body && typeof element.focus === 'function'
                    && element.isConnected && element.getClientRects().length
                    && getComputedStyle(element).visibility !== 'hidden';
            }
            function visibleSearchControl() {
                return Array.from(document.querySelectorAll('#search-trigger, [data-ff-search], [data-pp-search], [data-pc-search], [data-bt-search], [data-gx-search]'))
                    .find(usableFocusTarget);
            }
            function openSearch(opener) {
                if (overlay.classList.contains('active')) return;
                searchReturnTarget = usableFocusTarget(opener) ? opener : visibleSearchControl();
                overlay.hidden = false;
                if (viewport) {
                    fitSearchViewport();
                    viewport.addEventListener('resize', fitSearchViewport);
                    viewport.addEventListener('scroll', fitSearchViewport);
                }
                searchPagePosition = window.PageScrollStability
                    ? window.PageScrollStability.capture()
                    : {x: window.pageXOffset || 0, y: window.pageYOffset || 0};
                if (window.PageScrollStability) {
                    searchScrollLock = window.PageScrollStability.acquire(
                        'spotlight-search');
                }
                overlay.classList.add('active');
                overlay.style.background = 'rgba(15,23,42,0.5)';
                overlay.style.backdropFilter = 'blur(8px)';
                overlay.style.webkitBackdropFilter = 'blur(8px)';
                overlay.style.visibility = 'visible';
                overlay.style.pointerEvents = 'auto';
                overlay.style.transition = 'background 0.35s ease, backdrop-filter 0.35s ease, visibility 0s';
                var dialog = overlay.querySelector('.search-dialog');
                if (dialog) {
                    dialog.style.transform = 'scale(1) translateY(0)';
                    dialog.style.opacity = '1';
                }
                setTimeout(function() {
                    if (!overlay.classList.contains('active')) return;
                    if (window.PageScrollStability) {
                        window.PageScrollStability.focusWithoutScrolling(
                            input,
                            searchPagePosition);
                    } else {
                        input.focus();
                    }
                }, 100);
            }

            // 关闭搜索
            function closeSearch() {
                if (!overlay.classList.contains('active') && !searchScrollLock) return;
                if (document.activeElement === input
                    && typeof input.blur === 'function') {
                    input.blur();
                }
                overlay.classList.remove('active');
                if (viewport) {
                    viewport.removeEventListener('resize', fitSearchViewport);
                    viewport.removeEventListener('scroll', fitSearchViewport);
                }
                overlay.style.background = 'rgba(15,23,42,0)';
                overlay.style.backdropFilter = 'blur(0px)';
                overlay.style.webkitBackdropFilter = 'blur(0px)';
                overlay.style.visibility = 'hidden';
                overlay.style.pointerEvents = 'none';
                overlay.style.transition = 'background 0.35s ease, backdrop-filter 0.35s ease, visibility 0s 0.35s';
                setTimeout(function() {
                    if (!overlay.classList.contains('active')) overlay.hidden = true;
                }, 350);
                var dialog = overlay.querySelector('.search-dialog');
                if (dialog) {
                    dialog.style.transform = 'scale(0.95) translateY(-20px)';
                    dialog.style.opacity = '0';
                }
                input.value = '';
                updateInputState();
                let stablePosition = searchPagePosition;
                if (window.PageScrollStability && searchScrollLock) {
                    stablePosition = window.PageScrollStability.release(
                        searchScrollLock) || stablePosition;
                }
                searchScrollLock = null;
                searchPagePosition = null;
                const returnTarget = usableFocusTarget(searchReturnTarget) ? searchReturnTarget : visibleSearchControl();
                searchReturnTarget = null;
                if (window.PageScrollStability && returnTarget) {
                    window.PageScrollStability.focusWithoutScrolling(
                        returnTarget,
                        stablePosition);
                } else if (returnTarget) {
                    returnTarget.focus({preventScroll: true});
                }
            }

            // 更新输入状态
            function updateInputState() {
                var hasValue = input.value.trim().length > 0;
                if (clearBtn) {
                    clearBtn.classList.toggle('visible', hasValue);
                    clearBtn.style.display = hasValue ? 'inline-flex' : 'none';
                }
                if (submitBtn) {
                    submitBtn.classList.toggle('visible', hasValue);
                    submitBtn.style.display = hasValue ? 'inline-flex' : 'none';
                }
            }

            // 执行搜索
            function performSearch() {
                var keyword = input.value.trim();
                if (!keyword) return;
                if (submitBtn) {
                    submitBtn.classList.add('loading');
                    submitBtn.innerHTML = '<i class="fa fa-spinner fa-spin"></i>';
                }
                if (window.AirPageTransition && typeof window.AirPageTransition.show === 'function') {
                    window.AirPageTransition.show();
                }
                window.location.href = '/search?q=' + encodeURIComponent(keyword);
            }

            // 点击搜索图标
            trigger.addEventListener('click', function(e) {
                e.stopPropagation();
                openSearch(trigger);
            });
            if (closeBtn) closeBtn.addEventListener('click', closeSearch);

            // 点击遮罩关闭
            overlay.addEventListener('click', function(e) {
                if (e.target === overlay) {
                    closeSearch();
                }
            });

            // 输入监听
            input.addEventListener('input', updateInputState);

            // 清空按钮
            if (clearBtn) {
                clearBtn.addEventListener('click', function() {
                    input.value = '';
                    if (window.PageScrollStability) {
                        window.PageScrollStability.focusWithoutScrolling(
                            input,
                            window.PageScrollStability.capture());
                    } else {
                        input.focus();
                    }
                    updateInputState();
                });
            }

            // 搜索按钮
            if (submitBtn) {
                submitBtn.addEventListener('click', performSearch);
            }

            // 回车搜索
            input.addEventListener('keydown', function(e) {
                if (e.key === 'Enter' && !e.isComposing && e.keyCode !== 229) {
                    e.preventDefault();
                    performSearch();
                }
            });

            // Ctrl/Cmd + K 快捷键
            document.addEventListener('keydown', function(e) {
                if (e.isComposing || e.keyCode === 229) return;
                if ((e.ctrlKey || e.metaKey) && e.key === 'k') {
                    e.preventDefault();
                    if (overlay.classList.contains('active')) {
                        closeSearch();
                    } else {
                        openSearch(document.activeElement);
                    }
                }
                // ESC 关闭
                if (e.key === 'Escape' && overlay.classList.contains('active')) {
                    closeSearch();
                }
                if (e.key === 'Tab' && overlay.classList.contains('active')) {
                    const dialog = overlay.querySelector('.search-dialog');
                    const controls = dialog ? Array.from(dialog.querySelectorAll('a[href], button:not([disabled]), input:not([disabled]), [tabindex="0"]'))
                        .filter(function(el) { return el.getClientRects().length && getComputedStyle(el).visibility !== 'hidden'; }) : [];
                    if (controls.length) {
                        const first = controls[0], last = controls[controls.length - 1];
                        if (e.shiftKey && (document.activeElement === first || !dialog.contains(document.activeElement))) {
                            e.preventDefault(); last.focus();
                        } else if (!e.shiftKey && (document.activeElement === last || !dialog.contains(document.activeElement))) {
                            e.preventDefault(); first.focus();
                        }
                    }
                }
            });
        }
