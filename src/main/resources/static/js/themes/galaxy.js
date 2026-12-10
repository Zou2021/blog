// 星河主题：星空、打字机、导航与封面兜底；共享功能由 theme-kit.js 提供。
(function () {
    var motionQuery = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)');
    var reduceMotion = !!(motionQuery && motionQuery.matches);
    var motionListeners = [];
    function motionChanged(event) {
        reduceMotion = event.matches;
        motionListeners.forEach(function (listener) { listener(); });
    }
    if (motionQuery) {
        if (motionQuery.addEventListener) motionQuery.addEventListener('change', motionChanged);
        else if (motionQuery.addListener) motionQuery.addListener(motionChanged);
    }

    // 星点只在可见时以 24fps 绘制；隐藏标签页、离开首屏或开启减少动态效果都会停止。
    function starfield(canvas, density) {
        var ctx = canvas.getContext('2d');
        if (!ctx) return;
        var stars = [], w = 0, h = 0, visible = true, raf = 0, resizeRaf = 0, previous = 0;
        function draw(time) {
            ctx.clearRect(0, 0, w, h);
            for (var i = 0; i < stars.length; i++) {
                var star = stars[i];
                var alpha = reduceMotion ? star.a : star.a * (.65 + .35 * Math.sin(star.p + time * star.s));
                ctx.beginPath();
                ctx.arc(star.x, star.y, star.r, 0, Math.PI * 2);
                ctx.fillStyle = star.gold ? 'rgba(246,193,119,' + alpha + ')' : 'rgba(255,255,255,' + alpha + ')';
                ctx.fill();
            }
        }
        function stop() {
            if (raf) cancelAnimationFrame(raf);
            raf = 0;
            previous = 0;
        }
        function loop(time) {
            raf = 0;
            if (!visible || document.hidden || reduceMotion) return;
            if (!previous || time - previous >= 1000 / 24) {
                draw(time);
                previous = time;
            }
            raf = requestAnimationFrame(loop);
        }
        function sync() {
            stop();
            if (reduceMotion) draw(0);
            else if (visible && !document.hidden) raf = requestAnimationFrame(loop);
        }
        function resize() {
            var rect = canvas.getBoundingClientRect();
            var nextW = Math.max(1, Math.round(rect.width));
            var nextH = Math.max(1, Math.round(rect.height));
            if (nextW === w && nextH === h) return;
            w = nextW; h = nextH;
            var dpr = Math.min(window.devicePixelRatio || 1, 2);
            canvas.width = Math.round(w * dpr); canvas.height = Math.round(h * dpr);
            ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
            var count = Math.min(500, Math.round(w * h / (density || 2600)));
            stars = [];
            for (var i = 0; i < count; i++) {
                stars.push({ x: Math.random() * w, y: Math.random() * h, r: Math.random() * 1.1 + .25,
                    a: Math.random() * .65 + .25, s: Math.random() * .0008 + .00025,
                    p: Math.random() * Math.PI * 2, gold: Math.random() < .06 });
            }
            draw(0);
        }
        resize();
        window.addEventListener('resize', function () {
            if (resizeRaf) return;
            resizeRaf = requestAnimationFrame(function () { resizeRaf = 0; resize(); });
        }, { passive: true });
        document.addEventListener('visibilitychange', sync);
        window.addEventListener('pagehide', stop);
        window.addEventListener('pageshow', sync);
        motionListeners.push(sync);
        if ('IntersectionObserver' in window) {
            new IntersectionObserver(function (entries) {
                visible = entries[0].isIntersecting;
                sync();
            }).observe(canvas);
        }
        sync();
    }

    // 轮播在首屏可见且标签页活跃时运行；单条标语打完即停，减少动态效果时直接呈现完整内容。
    function typed(el) {
        var list;
        try { list = JSON.parse(el.getAttribute('data-gx-typed') || '[]'); } catch (error) { list = []; }
        if (!Array.isArray(list)) return;
        list = list.filter(function (text) { return typeof text === 'string' && text.length; });
        if (!list.length) return;
        var words = list.map(function (text) { return Array.from(text); });
        var index = 0, position = 0, deleting = false, timer = 0, visible = true, done = false;
        function stop() { clearTimeout(timer); timer = 0; }
        function tick() {
            timer = 0;
            if (reduceMotion || document.hidden || !visible || done) return;
            var text = words[index];
            position += deleting ? -1 : 1;
            el.textContent = text.slice(0, position).join('');
            var delay = deleting ? 36 : 90;
            if (!deleting && position >= text.length) {
                if (list.length === 1) { done = true; return; }
                deleting = true; delay = 3200;
            } else if (deleting && position <= 0) {
                deleting = false; index = (index + 1) % list.length; delay = 360;
            }
            timer = setTimeout(tick, delay);
        }
        function sync() {
            stop();
            if (reduceMotion) {
                el.textContent = list[0];
                index = 0; position = words[0].length; deleting = false;
                done = list.length === 1;
            } else if (visible && !document.hidden && !done) {
                timer = setTimeout(tick, 300);
            }
        }
        if ('IntersectionObserver' in window) {
            new IntersectionObserver(function (entries) { visible = entries[0].isIntersecting; sync(); }).observe(el);
        }
        document.addEventListener('visibilitychange', sync);
        window.addEventListener('pagehide', stop);
        window.addEventListener('pageshow', sync);
        motionListeners.push(sync);
        sync();
    }

    ThemeKit.onReady(function () {
        Array.prototype.forEach.call(document.querySelectorAll('canvas[data-gx-stars]'), function (canvas) {
            starfield(canvas, Number(canvas.getAttribute('data-gx-stars')) || 2600);
        });
        Array.prototype.forEach.call(document.querySelectorAll('[data-gx-typed]'), typed);
        ThemeKit.scrollClass(document.querySelector('.gx-nav'), 'is-solid', 40);
        var menu = document.getElementById('gx-menu-btn');
        if (menu) {
            ThemeKit.mobileNav({
                toggle: menu, openClass: 'gx-nav-open', firstItem: '.gx-nav-links a',
                focusBoxes: [menu.closest('.gx-nav')], inside: '.gx-nav', links: '.gx-nav-links a', breakpoint: 860
            });
        }
        ThemeKit.forward('[data-gx-theme]', 'blog-theme-toggle');
        var life = document.querySelector('.gx-side-life');
        if (life && window.matchMedia && window.matchMedia('(max-width: 768px)').matches) life.open = false;
        Array.prototype.forEach.call(document.querySelectorAll('.gx-hero-down, .gx-observe-btn'), function (link) {
            link.addEventListener('click', function (event) {
                var target = document.querySelector(link.getAttribute('href'));
                if (!target) return;
                event.preventDefault();
                target.scrollIntoView({ behavior: reduceMotion ? 'auto' : 'smooth', block: 'start' });
            });
        });
        ThemeKit.dropBrokenImages('.gx-card-cover img', function (img) {
            var card = img.closest('.gx-card');
            if (img.parentNode) img.parentNode.removeChild(img);
            if (card) {
                card.classList.add('no-cover');
                card.style.removeProperty('--gx-img');
            }
        });
    });
})();
