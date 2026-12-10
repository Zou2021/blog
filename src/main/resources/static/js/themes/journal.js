// 青简主题：阅读进度、手机抽屉、搜索/明暗切换、分类滚动、标签折叠和封面兜底。
// 代码高亮、菜单开合等各主题共用的部分在 theme-kit.js（先于本文件加载）。
(function () {
    var reduceMotion = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    var each = ThemeKit.each;
    // 窄屏下 body 才是滚动容器（见 blog 的滚动容器说明），两处都要看
    function scrollTop() { return window.pageYOffset || document.documentElement.scrollTop || document.body.scrollTop || 0; }
    function scrollHeight() {
        var el = document.body.scrollTop > 0 ? document.body : document.scrollingElement || document.documentElement;
        return Math.max(1, el.scrollHeight - el.clientHeight);
    }

    ThemeKit.onReady(function () {

        // Reading progress keeps the navigation stable and available at every scroll position.
        var bar = document.querySelector('.ff-progress i'), nav = document.querySelector('.ff-nav'), ticking = false;
        function onScroll() {
            if (ticking) return;
            ticking = true;
            requestAnimationFrame(function () {
                // A dialog temporarily fixes the body and makes viewport scrollY
                // zero. That is not user scrolling; keep the reading/nav state.
                if (document.body.classList.contains('air-page-scroll-locked')) {
                    ticking = false;
                    return;
                }
                var y = scrollTop();
                if (bar) bar.style.transform = 'scaleX(' + Math.min(1, y / scrollHeight()) + ')';
                if (nav) nav.classList.toggle('is-scrolled', y > 8);
                ticking = false;
            });
        }
        window.addEventListener('scroll', onScroll, { passive: true });
        document.body.addEventListener('scroll', onScroll, { passive: true });
        window.addEventListener('resize', onScroll, { passive: true });
        onScroll();

        // 手机菜单：参考站的右侧抽屉滑出（CSS 做动画），下面压一层遮罩；
        // 点遮罩、点抽屉外、点条目、点抽屉里的 ×、按 Esc 都收起，窗口拉宽回到桌面布局时也收起
        var menu = document.getElementById('ff-menu-btn'), panel = document.getElementById('ff-menu-panel');
        if (menu && panel) {
            // 抽屉在 header 外面：焦点在顶栏和抽屉之间移动不算离开，移到页面别处才收起
            ThemeKit.mobileNav({
                toggle: menu, openClass: 'ff-menu-open', firstItem: '.ff-menu-panel a',
                focusBoxes: [menu.closest('.ff-nav'), panel], inside: '.ff-menu-panel', links: '.ff-menu-panel a',
                closeButtons: '[data-ff-menu-close]', breakpoint: 1023, stopToggleClick: true
            });
        }
        // 窄屏的搜索小按钮 / 明暗按钮：转发给原来的 #search-trigger、#blog-theme-toggle（含过渡动画与本地记忆）
        ThemeKit.forward('[data-ff-search]', 'search-trigger');
        ThemeKit.forward('[data-ff-theme]', 'blog-theme-toggle');
        // 分类条：当前分类滚进可见区；滚到最左时左侧不再渐隐
        each('[data-ff-scroll]', function (box) {
            var active = box.querySelector('.is-active');
            // 按两者的实际位置算：滚动区没有定位，offsetLeft 量的是整张卡片，会把首页、归档两颗胶囊的宽度多算进去
            if (active) {
                var a = active.getBoundingClientRect(), b = box.getBoundingClientRect();
                box.scrollLeft = Math.max(0, box.scrollLeft + a.left - b.left - (box.clientWidth - a.width) / 2);
            }
            // 电脑上加左右箭头（右边硬切看不出还能滑，10-08）；滚到头的那一侧箭头和渐隐一起撤掉
            var bar = box.parentNode, prev = null, next = null;
            if (window.matchMedia && window.matchMedia('(hover: hover) and (pointer: fine)').matches) {
                var arrow = function (dir, label) {
                    var btn = document.createElement('button');
                    btn.type = 'button';
                    btn.className = 'ff-catbar-arrow ff-catbar-arrow-' + dir;
                    btn.setAttribute('aria-label', label);
                    btn.innerHTML = dir === 'prev' ? '<i class="fa fa-angle-left" aria-hidden="true"></i>' : '<i class="fa fa-angle-right" aria-hidden="true"></i>';
                    btn.addEventListener('click', function () {
                        box.scrollBy({ left: (dir === 'prev' ? -1 : 1) * box.clientWidth * 0.7, behavior: reduceMotion ? 'auto' : 'smooth' });
                    });
                    bar.appendChild(btn);
                    return btn;
                };
                prev = arrow('prev', '向左查看分类');
                next = arrow('next', '向右查看分类');
            }
            var edge = function () {
                var atStart = box.scrollLeft < 4;
                var atEnd = box.scrollLeft + box.clientWidth >= box.scrollWidth - 4;
                box.classList.toggle('at-start', atStart);
                box.classList.toggle('at-end', atEnd);
                if (prev) {
                    prev.style.left = box.offsetLeft + 'px';
                    prev.hidden = atStart;
                    next.hidden = atEnd;
                }
            };
            box.addEventListener('scroll', edge, { passive: true });
            window.addEventListener('resize', edge, { passive: true });
            if (document.fonts) {
                document.fonts.ready.then(edge);
                if (document.fonts.addEventListener) document.fonts.addEventListener('loadingdone', edge);
            }
            edge();
        });
        // 标签云太长就先收起
        var collapseId = 0;
        each('[data-ff-collapse]', function (box) {
            if (box.scrollHeight <= 220) return;
            box.classList.add('is-collapsed');
            var btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'ff-collapse-btn';
            if (!box.id) box.id = 'ff-tags-' + (++collapseId);
            btn.setAttribute('aria-controls', box.id);
            btn.setAttribute('aria-expanded', 'false');
            btn.innerHTML = '<i class="fa fa-angle-down" aria-hidden="true"></i><span>展开全部</span>';
            btn.addEventListener('click', function () {
                var collapsed = box.classList.toggle('is-collapsed');
                btn.setAttribute('aria-expanded', String(!collapsed));
                btn.querySelector('span').textContent = collapsed ? '展开全部' : '收起';
                btn.querySelector('i').className = 'fa ' + (collapsed ? 'fa-angle-down' : 'fa-angle-up');
            });
            box.parentNode.appendChild(btn);
        });
        // 归档：日期拆成「月-」和「日」两段，手机上按月分组后只显示日（样式见 theme.css 末尾）
        each('.ff-archive .archive-index-entry time', function (t) {
            var m = /^(\d{2}-)(\d{2})$/.exec((t.textContent || '').trim());
            if (m) t.innerHTML = '<span class="ff-arch-m">' + m[1] + '</span>' + m[2];
        });
        // 封面图加载失败就撤掉整个封面，卡片按无封面排
        ThemeKit.dropBrokenImages('.ff-post-cover img', function (img) {
            var cover = img.closest('.ff-post-cover'), card = img.closest('.ff-post-card');
            if (cover) cover.parentNode.removeChild(cover);
            if (card) card.classList.add('no-cover');
        });
        ThemeKit.dropBrokenImages('.ff-banner-image img', function (img) {
            var figure = img.closest('.ff-banner-image'), layout = img.closest('.ff-banner-inner');
            if (figure) figure.remove();
            if (layout) layout.classList.remove('has-cover');
        });
        // 左栏「在一起」：大号天数 + 时 / 分 / 秒三枚小胶囊，起点写在卡片的 data-ff-love 上（北京时间）。
        // 青简不再用共享的 #span_dt_dt 计时器；页面在后台时不更新
        each('[data-ff-love]', function (card) {
            var since = Date.parse(card.getAttribute('data-ff-love'));
            var days = card.querySelector('[data-ff-love-days]'), h = card.querySelector('[data-ff-love-h]'),
                m = card.querySelector('[data-ff-love-m]'), sec = card.querySelector('[data-ff-love-s]');
            if (isNaN(since) || !days || !h || !m || !sec) return;
            var pad = function (n) { return n < 10 ? '0' + n : String(n); };
            var put = function (el, v) { if (el.textContent !== v) el.textContent = v; };
            var tick = function () {
                if (document.hidden) return;
                var t = Math.max(0, Date.now() - since);
                put(days, String(Math.floor(t / 86400000)));
                put(h, pad(Math.floor(t % 86400000 / 3600000)));
                put(m, pad(Math.floor(t % 3600000 / 60000)));
                put(sec, pad(Math.floor(t % 60000 / 1000)));
            };
            tick();
            setInterval(tick, 1000);
            document.addEventListener('visibilitychange', tick);
        });
        // 屏幕外的装饰动画暂停（首屏波浪 / 箭头 / 光标、「在一起」的心跳、天气图标）：合成线程上的动画
        // 在每个主帧仍要主线程更新一遍样式，滚动时页面每帧都在白算（样式见 theme.css 的 is-offscreen）
        if ('IntersectionObserver' in window) {
            var offscreen = new IntersectionObserver(function (entries) {
                entries.forEach(function (entry) { entry.target.classList.toggle('is-offscreen', !entry.isIntersecting); });
            });
            each('.ff-banner, .ff-together, #footer-weather', function (el) { offscreen.observe(el); });
        }
    });
})();
