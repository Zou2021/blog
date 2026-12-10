/* Behaviors shared by all six blog shells; no theme or user preference is changed here. */
(function () {
    'use strict';
    if (window.BlogExperience) { window.BlogExperience.refresh(); return; }
    var root = document.documentElement;
    var themeButtons = '[data-air-theme], [data-pp-theme], [data-pc-theme], [data-bt-theme], [data-gx-theme], [data-ff-theme]';
    var dispose = [];
    var boundBody = null, boundMain = null;

    function ready() {
        var body = document.body;
        if (!body) return;
        var main = document.querySelector('main, .main-content, .main-content-wrap, .post-page-wrapper, .cat-container');
        if (body === boundBody && main === boundMain && body.querySelector('.blog-skip-link')) return;
        dispose.forEach(function (cleanup) { cleanup(); });
        dispose = [];
        boundBody = body; boundMain = main;
        var previousSkip = body.querySelector('.blog-skip-link');
        if (previousSkip) previousSkip.remove();
        function listen(element, event, handler, options) {
            element.addEventListener(event, handler, options);
            dispose.push(function () { element.removeEventListener(event, handler, options); });
        }
        var menu = document.querySelector('.navbar-mobile-menu');
        var menuTrigger = menu && menu.querySelector('.icon-menu');
        var scrollLock = null;
        dispose.push(function () {
            if (scrollLock && window.PageScrollStability) window.PageScrollStability.release(scrollLock);
            root.classList.remove('blog-nav-open');
        });

        function syncMenus() {
            var open = ['pp-nav-open', 'pc-drawer-open', 'gx-nav-open', 'ff-menu-open'].some(function (name) {
                return body.classList.contains(name);
            }) || !!(menu && menu.classList.contains('is-open'));
            if (open && !scrollLock && window.PageScrollStability) {
                scrollLock = window.PageScrollStability.acquire('theme-navigation');
            } else if (!open && scrollLock && window.PageScrollStability) {
                window.PageScrollStability.release(scrollLock);
                scrollLock = null;
            }
            root.classList.toggle('blog-nav-open', open);
            if (menuTrigger) menuTrigger.setAttribute('aria-expanded', String(menu.classList.contains('is-open')));
        }
        var menus = new MutationObserver(syncMenus);
        dispose.push(function () { menus.disconnect(); });
        menus.observe(body, {attributes: true, attributeFilter: ['class']});
        if (menu) menus.observe(menu, {attributes: true, attributeFilter: ['class']});
        syncMenus();

        // The original shell uses a span for its burger. Keep the existing click behavior and add keyboard access.
        if (menuTrigger) {
            menuTrigger.setAttribute('role', 'button');
            menuTrigger.setAttribute('tabindex', '0');
            menuTrigger.setAttribute('aria-label', '打开或关闭导航菜单');
            listen(menuTrigger, 'keydown', function (event) {
                if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); menu.click(); }
            });
            listen(document, 'keydown', function (event) {
                if (event.key === 'Escape' && menu.classList.contains('is-open') && typeof window.closeMobileMenu === 'function') {
                    window.closeMobileMenu(); menuTrigger.focus();
                }
            });
            menu.querySelectorAll('a').forEach(function (link) {
                listen(link, 'click', function (event) {
                    event.stopPropagation();
                    if (typeof window.closeMobileMenu === 'function') window.closeMobileMenu();
                });
            });
            listen(window, 'resize', function () {
                if (window.innerWidth > 1024 && typeof window.closeMobileMenu === 'function') window.closeMobileMenu();
            }, {passive: true});
        }

        function syncThemeButtons() {
            var dark = root.dataset.blogTheme === 'dark';
            document.querySelectorAll(themeButtons).forEach(function (button) {
                button.setAttribute('aria-pressed', String(dark));
                button.setAttribute('aria-label', dark ? '切换到白天模式' : '切换到黑夜模式');
                button.setAttribute('title', dark ? '切换到白天模式' : '切换到黑夜模式');
            });
        }
        var palette = new MutationObserver(syncThemeButtons);
        palette.observe(root, {attributes: true, attributeFilter: ['data-blog-theme']});
        dispose.push(function () { palette.disconnect(); });
        syncThemeButtons();
        document.querySelectorAll('[data-air-theme]').forEach(function (button) {
            listen(button, 'click', function () {
                var original = document.getElementById('blog-theme-toggle');
                if (original) original.click();
            });
        });

        // Friend sites and visitor avatars may disappear independently of this site.
        // Replace a failed image with an initial rather than leaving a broken-image icon in a finished layout.
        document.querySelectorAll('.friend-avatar img, .comment .avatar img').forEach(function (image) {
            function fallback() {
                var frame = image.closest('.friend-avatar, .avatar');
                if (!frame || frame.querySelector('.blog-avatar-fallback')) return;
                var item = image.closest('.friend-item, .comment');
                var label = item && item.querySelector('.friend-name, .author');
                var initial = Array.from(label ? label.textContent.trim() : '访')[0] || '访';
                var replacement = document.createElement('span');
                replacement.className = 'blog-avatar-fallback';
                replacement.setAttribute('aria-hidden', 'true');
                replacement.textContent = initial;
                frame.appendChild(replacement);
                image.remove();
            }
            image.addEventListener('error', fallback, {once: true});
            if (image.complete && image.currentSrc && image.naturalWidth === 0) fallback();
        });

        if (main) {
            if (!main.id) main.id = 'blog-main-content';
            var skip = document.createElement('a');
            skip.className = 'blog-skip-link';
            skip.href = '#' + main.id;
            skip.textContent = '跳到正文';
            skip.addEventListener('click', function (event) {
                event.preventDefault();
                if (!main.hasAttribute('tabindex')) main.setAttribute('tabindex', '-1');
                main.focus({preventScroll: true});
                main.scrollIntoView({block: 'start', behavior: 'auto'});
            });
            body.insertBefore(skip, body.firstChild);
        }

        document.querySelectorAll('nav a[href]').forEach(function (link) {
            if (link.hash || link.getAttribute('href').indexOf('javascript:') === 0) return;
            if (link.origin === location.origin && link.pathname === location.pathname && link.search === location.search) {
                link.setAttribute('aria-current', 'page');
            }
        });
        document.querySelectorAll('nav a.is-disabled').forEach(function (link) {
            link.setAttribute('aria-disabled', 'true');
            link.setAttribute('tabindex', '-1');
            listen(link, 'click', function (event) { event.preventDefault(); });
        });

        var articleContent = document.getElementById('article-content');
        function measureCode() {
            if (!articleContent) return;
            var tableIndex = 0;
            articleContent.querySelectorAll('pre, .responsive-table').forEach(function (block) {
                var isTable = block.classList.contains('responsive-table');
                var label = isTable ? '表格 ' + (++tableIndex) + '，可左右滚动' : '代码，可横向滚动';
                if (block.scrollWidth > block.clientWidth + 1) {
                    block.setAttribute('tabindex', '0');
                    block.setAttribute('role', 'region');
                    block.setAttribute('aria-label', label);
                } else if (block.getAttribute('aria-label') === label) {
                    block.removeAttribute('tabindex'); block.removeAttribute('role'); block.removeAttribute('aria-label');
                }
            });
        }
        if (articleContent && window.ResizeObserver) {
            var resize = new ResizeObserver(measureCode);
            resize.observe(articleContent);
            dispose.push(function () { resize.disconnect(); });
        }
        if (articleContent) {
            var contentChanges = new MutationObserver(measureCode);
            contentChanges.observe(articleContent, {childList: true, subtree: true});
            dispose.push(function () { contentChanges.disconnect(); });
        }
        measureCode();
    }
    window.BlogExperience = {refresh: ready};
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', ready); else ready();
    // BFCache restores the same DOM and keeps its handlers; refresh only if the content has actually changed.
    window.addEventListener('pageshow', ready);
})();
