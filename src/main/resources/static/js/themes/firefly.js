// 流萤主题（firefly）的页面行为：首屏打字机、阅读进度条、手机抽屉菜单、搜索/明暗按钮转发、分类条滚动、
// 标签云折叠、封面失败兜底。（2026-10-01 右栏的时钟问候、发文日历随右栏一起删了）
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

    // Layout complete sentences once. Only the glyph and caret opacity change while typing.
    function typed(el) {
        var phrases;
        try { phrases = JSON.parse(el.getAttribute('data-ff-typed')); } catch (_) { return; }
        if (!Array.isArray(phrases)) return;
        phrases = phrases.filter(function (phrase) { return typeof phrase === 'string' && phrase.length; });
        if (!phrases.length) return;
        el.textContent = phrases[0];
        var motion = window.matchMedia('(prefers-reduced-motion: reduce)');
        if (!el.animate || motion.matches) return;

        var banner = el.closest('.ff-banner');
        var segmenter = window.Intl && Intl.Segmenter ? new Intl.Segmenter('zh', {granularity: 'grapheme'}) : null;
        var lines = phrases.map(function (text) {
            var line = document.createElement('span');
            line.className = 'ff-typed-line';
            var chars = segmenter ? Array.from(segmenter.segment(text), function (s) { return s.segment; }) : Array.from(text);
            chars.forEach(function (ch) {
                var glyph = document.createElement('span');
                glyph.className = 'ff-typed-glyph';
                glyph.appendChild(document.createTextNode(ch));
                var caret = document.createElement('i');
                caret.className = 'ff-typed-caret';
                caret.setAttribute('aria-hidden', 'true');
                glyph.appendChild(caret);
                line.appendChild(glyph);
            });
            return line;
        });
        el.replaceChildren.apply(el, lines);
        var index = 0, animations = [];
        function syncPlayback() {
            var paused = document.hidden || banner.classList.contains('is-offscreen') ||
                document.documentElement.classList.contains('blog-theme-switching');
            animations.forEach(function (animation) {
                if (paused) animation.pause();
                else if (animation.playState === 'paused') animation.play();
            });
        }
        function playLine() {
            var line = lines[index], count = line.children.length;
            var typeMs = 90, eraseMs = 36, eraseStart = (count - 1) * typeMs + 2600;
            var duration = eraseStart + (count - 1) * eraseMs + 420;
            function key(time, opacity) {
                return {offset: time / duration, opacity: opacity, easing: 'steps(1, end)'};
            }
            function animate(node, frames) {
                animations.push(node.animate(frames, {duration: duration, fill: 'both'}));
            }
            line.classList.add('is-typing');
            Array.prototype.forEach.call(line.children, function (glyph, i) {
                var show = i * typeMs, hide = eraseStart + (count - i - 1) * eraseMs;
                var visible = [key(0, 0), key(show, 1), key(hide, 0), key(duration, 0)];
                animate(glyph, visible);
                var cursor = [key(0, 0), key(show, 1)];
                if (i < count - 1) cursor.push(key(show + typeMs, 0), key(hide - eraseMs, 1));
                cursor.push(key(hide, 0), key(duration, 0));
                animate(glyph.lastChild, cursor);
            });
            animations[0].onfinish = function () {
                line.classList.remove('is-typing');
                animations.forEach(function (animation) { animation.cancel(); });
                animations = [];
                index = (index + 1) % lines.length;
                playLine();
            };
            syncPlayback();
        }
        var visibility = new MutationObserver(syncPlayback);
        visibility.observe(banner, {attributes: true, attributeFilter: ['class']});
        visibility.observe(document.documentElement, {attributes: true, attributeFilter: ['class']});
        document.addEventListener('visibilitychange', syncPlayback);
        playLine();
    }

    ThemeKit.onReady(function () {
        each('[data-ff-typed]', typed);

        // 阅读进度条 + 顶栏：向下滚时收起，向上滚时回来（参考站 dynamic-navbar）
        var bar = document.querySelector('.ff-progress i'), nav = document.querySelector('.ff-nav'), last = scrollTop(), ticking = false;
        var home = !!document.querySelector('.ff-banner.is-home');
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
                // 首页没滚动时顶栏透明（参考站同款），一滚动就恢复毛玻璃
                if (nav && home) nav.classList.toggle('is-top', y < 8);
                // 过滤触控板与手机惯性滚动的小幅回弹；键盘操作顶栏时让按钮保持可见。
                var delta = y - last;
                if (nav) {
                    if (y < 80 || document.body.classList.contains('ff-menu-open') || nav.querySelector(':focus-visible')) {
                        nav.classList.remove('is-hidden');
                    } else if (Math.abs(delta) > 6) {
                        nav.classList.toggle('is-hidden', delta > 0 && y > 240);
                    }
                }
                if (Math.abs(delta) > 6 || y < 80) last = y;
                ticking = false;
            });
        }
        window.addEventListener('scroll', onScroll, { passive: true });
        document.body.addEventListener('scroll', onScroll, { passive: true });
        window.addEventListener('resize', onScroll, { passive: true });
        if (nav) nav.addEventListener('focusin', function () { nav.classList.remove('is-hidden'); });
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
        // 首屏向下箭头
        each('.ff-banner-down', function (a) {
            a.addEventListener('click', function (e) {
                var target = document.querySelector(a.getAttribute('href'));
                if (!target) return;
                e.preventDefault();
                target.scrollIntoView({ behavior: reduceMotion ? 'auto' : 'smooth', block: 'start' });
            });
        });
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
        // 左栏「在一起」：大号天数 + 时 / 分 / 秒三枚小胶囊，起点写在卡片的 data-ff-love 上（北京时间）。
        // 流萤不再用共享的 #span_dt_dt 计时器；页面在后台时不更新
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
