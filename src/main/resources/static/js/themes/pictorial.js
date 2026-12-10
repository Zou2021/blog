// 画报主题（pictorial）的页面行为：手机端抽屉边栏（带左滑收起）、边栏里的搜索 / 明暗按钮转发、封面兜底。
// 代码高亮、「在一起」计时等各主题共用的部分在 theme-kit.js（先于本文件加载）。
(function () {
    ThemeKit.onReady(function () {
        var body = document.body;
        var toggle = document.getElementById('pc-drawer-toggle');
        var backdrop = document.getElementById('pc-drawer-backdrop');
        var sidebar = document.getElementById('pc-sidebar');
        var drawerMedia = window.matchMedia('(max-width: 1024px)');
        var drag = null;

        // 遮罩改用类名控制显隐（原来切 hidden 属性，出现和消失都是一下子，没法做淡入淡出）
        if (backdrop) {
            backdrop.hidden = false;
            backdrop.setAttribute('aria-hidden', 'true');
        }
        function setDrawer(open) {
            open = !!open && drawerMedia.matches;
            var returnFocus = !open && sidebar && sidebar.contains(document.activeElement);
            body.classList.toggle('pc-drawer-open', open);
            if (toggle) {
                toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
                toggle.setAttribute('aria-label', open ? '关闭菜单' : '打开菜单');
                if (returnFocus && toggle.getClientRects().length) toggle.focus();
            }
            if (backdrop) backdrop.classList.toggle('is-open', open);
            if (sidebar) {
                // 收起的抽屉不能被 Tab 或读屏器进入；桌面侧栏始终可访问。
                sidebar.inert = drawerMedia.matches && !open;
                if (drawerMedia.matches && !open) sidebar.setAttribute('aria-hidden', 'true');
                else sidebar.removeAttribute('aria-hidden');
            }
        }
        function syncDrawerViewport() {
            drag = null;
            if (sidebar) { sidebar.style.transition = ''; sidebar.style.transform = ''; }
            if (backdrop) { backdrop.style.transition = ''; backdrop.style.opacity = ''; }
            setDrawer(false);
        }
        if (drawerMedia.addEventListener) drawerMedia.addEventListener('change', syncDrawerViewport);
        else drawerMedia.addListener(syncDrawerViewport);
        setDrawer(false);
        // 键盘：用回车 / 空格打开时焦点移到抽屉里第一个导航项（点按的 detail 不为 0，焦点不动）；用 Tab 把焦点移出抽屉时收起
        if (toggle) toggle.addEventListener('click', function (e) {
            var open = !body.classList.contains('pc-drawer-open');
            setDrawer(open);
            var first = open && e.detail === 0 && sidebar && sidebar.querySelector('.pc-nav a');
            if (first) first.focus();
        });
        if (sidebar) sidebar.addEventListener('focusout', function (e) {
            if (body.classList.contains('pc-drawer-open') && e.relatedTarget && !sidebar.contains(e.relatedTarget) && e.relatedTarget !== toggle) setDrawer(false);
        });
        if (backdrop) backdrop.addEventListener('click', function () { setDrawer(false); });
        Array.prototype.forEach.call(document.querySelectorAll('[data-pc-drawer-close]'), function (btn) {
            btn.addEventListener('click', function () { setDrawer(false); });
        });
        if (sidebar) {
            sidebar.addEventListener('click', function (e) {
                if (e.target.closest('.pc-nav a')) setDrawer(false);
            });
        }
        document.addEventListener('keydown', function (e) {
            if (e.key === 'Escape' && body.classList.contains('pc-drawer-open')) {
                setDrawer(false);
                if (toggle && toggle.getClientRects().length) toggle.focus();
            }
        });

        // 手机上在抽屉里向左滑就收起：抽屉跟着手指走、遮罩跟着变淡，松手时滑过三分之一或快速一甩就关，否则弹回；
        // 竖着滑（滚动抽屉内容）和向右滑不处理
        if (sidebar && 'ontouchstart' in window) {
            sidebar.addEventListener('touchstart', function (e) {
                if (!drawerMedia.matches || !body.classList.contains('pc-drawer-open') || e.touches.length !== 1) return;
                drag = { x: e.touches[0].clientX, y: e.touches[0].clientY, at: Date.now(), dx: 0, horizontal: null };
            }, { passive: true });
            sidebar.addEventListener('touchmove', function (e) {
                if (!drag) return;
                var mx = e.touches[0].clientX - drag.x, my = e.touches[0].clientY - drag.y;
                if (drag.horizontal === null) {
                    if (Math.abs(mx) < 8 && Math.abs(my) < 8) return;
                    drag.horizontal = Math.abs(mx) > Math.abs(my) && mx < 0;
                    if (!drag.horizontal) { drag = null; return; }
                    sidebar.style.transition = 'none';
                    if (backdrop) backdrop.style.transition = 'none';
                }
                drag.dx = Math.min(0, mx);
                sidebar.style.transform = 'translateX(' + drag.dx + 'px)';
                if (backdrop) backdrop.style.opacity = String(Math.max(0, 1 + drag.dx / sidebar.offsetWidth));
            }, { passive: true });
            var endDrag = function () {
                if (!drag) return;
                var close = drag.horizontal && (drag.dx < -sidebar.offsetWidth / 3 || (drag.dx < -30 && Date.now() - drag.at < 250));
                drag = null;
                sidebar.style.transition = '';
                sidebar.style.transform = '';
                if (backdrop) { backdrop.style.transition = ''; backdrop.style.opacity = ''; }
                if (close) setDrawer(false);
            };
            sidebar.addEventListener('touchend', endDrag);
            sidebar.addEventListener('touchcancel', endDrag);
        }

        // 边栏的搜索按钮：site-header.js 只认 #search-trigger（手机顶栏那一个），这里转发过去
        ThemeKit.forward('[data-pc-search]', 'search-trigger', function () { setDrawer(false); });
        // 边栏的明暗按钮转发给原来的 #blog-theme-toggle（含过渡动画与本地记忆）
        ThemeKit.forward('[data-pc-theme]', 'blog-theme-toggle');
        function syncThemeLabel() {
            var dark = document.documentElement.getAttribute('data-blog-theme') === 'dark';
            Array.prototype.forEach.call(document.querySelectorAll('.pc-theme-label'), function (el) {
                el.textContent = dark ? '白天模式' : '黑夜模式';
            });
        }
        syncThemeLabel();
        if (window.MutationObserver) {
            new MutationObserver(syncThemeLabel).observe(document.documentElement, { attributes: true, attributeFilter: ['data-blog-theme'] });
        }

        // 封面图加载失败（防盗链、图片被删）就撤掉，露出底下的色块与首字
        ThemeKit.dropBrokenImages('.pc-card-cover img', function (img) {
            if (img.parentNode) img.parentNode.removeChild(img);
        });
    });
})();
