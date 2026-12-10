(function () {
    'use strict';

    // 白天 / 黑夜切换：盖住整页的一片天空，天色在白天与夜空之间渐变、星星淡入，太阳沿弧线落下、月亮升起（反向切换则月落日出），
    // 页面在天空底下换好配色，天空播完淡出。约 1.26 秒，六套主题共用；系统开了「减少动态效果」就直接切换。
    // 2026-09-30 曾换成从点击处圆形扩散，10-02 用户要回这个日月动画，并要求「确保动画流畅」。
    //
    // 流畅：以前整片天空画在一张全屏 canvas 上、每帧在主线程重画（低端手机 30 帧），换配色时整页重算样式又让它卡一下。
    // 现在天空是两层渐变交叉淡入淡出（逐像素和按色标插值的结果相同），太阳、月亮用同一套画法各画一次成小图，
    // 只靠 transform / opacity 沿原来的弧线移动 —— 全部交给合成线程，主线程换配色、忙别的都不影响它
    const STORAGE_KEY = 'blog-color-theme';
    const TRANSITION_DURATION = 1260;
    const SKY_DURATION = 1000;
    const STEPS = 40;
    const STYLE_ID = 'blog-theme-transition-style';
    const DAY_STOPS = [[110, 175, 230], [160, 210, 245], [210, 232, 250], [255, 232, 200]];
    const NIGHT_STOPS = [[8, 12, 28], [14, 20, 42], [24, 30, 58], [42, 28, 62]];
    const OFFSETS = [0, .35, .7, 1];

    // 样式由脚本注入：以前画布的样式写在云笺的 airjournal.css 里，五套新主题不加载那个文件，画布没有定位、挂在页面最底下，等于看不到
    function injectStyle() {
        if (document.getElementById(STYLE_ID)) return;
        const style = document.createElement('style');
        style.id = STYLE_ID;
        style.textContent = [
            '.blog-theme-sky{position:fixed;inset:0;z-index:2147483600;overflow:hidden;pointer-events:auto;contain:strict;will-change:opacity;}',
            '.blog-theme-sky>*{position:absolute;left:0;top:0;}',
            '.blog-theme-sky-layer,.blog-theme-sky-stars{right:0;bottom:0;will-change:opacity;}',
            '.blog-theme-sky-stars i{position:absolute;background:#fff;}',
            '.blog-theme-sky-body{will-change:transform,opacity;}',
            'html.blog-theme-switching body>*:not(.blog-theme-sky){pointer-events:none!important;}',
            // 天空底下一次换好配色、页面上的动画先停住：各元素的颜色过渡照常播放的话整页要逐帧重绘，反正都被盖住了
            'html.blog-theme-switching *,html.blog-theme-switching *::before,html.blog-theme-switching *::after{',
            'transition:none!important;animation-play-state:paused!important;}'
        ].join('');
        document.head.appendChild(style);
    }

    function easeInOutCubic(value) {
        return value < .5
            ? 4 * value * value * value
            : 1 - Math.pow(-2 * value + 2, 3) / 2;
    }

    function skyGradient(stops) {
        return 'linear-gradient(180deg,' + stops.map(function (color, index) {
            return 'rgb(' + color.join(',') + ') ' + (OFFSETS[index] * 100) + '%';
        }).join(',') + ')';
    }

    // 日月走的弧线：左低 → 正中最高 → 右低。离场的从正中走到右边落下，进场的从左边升到正中
    function celestialPosition(progress, width, height) {
        return {
            x: width * progress,
            y: .18 * height + Math.pow(progress - .5, 2) * height * 2.4
        };
    }

    function drawSun(context, x, y, radius) {
        const gradient = context.createRadialGradient(
            x - radius * .25, y - radius * .3, radius * .06,
            x, y, radius
        );
        gradient.addColorStop(0, '#fffef5');
        gradient.addColorStop(.25, '#fff1a8');
        gradient.addColorStop(.65, '#ffd25a');
        gradient.addColorStop(1, '#ffa824');
        context.save();
        context.beginPath();
        context.arc(x, y, radius, 0, Math.PI * 2);
        context.fillStyle = gradient;
        context.shadowColor = 'rgba(255, 210, 90, .42)';
        context.shadowBlur = radius * .55;
        context.fill();
        context.restore();
    }

    function drawMoon(context, x, y, radius) {
        const gradient = context.createRadialGradient(
            x - radius * .35, y - radius * .35, radius * .12,
            x, y, radius
        );
        gradient.addColorStop(0, '#f8fafc');
        gradient.addColorStop(.55, '#dbe4f0');
        gradient.addColorStop(1, '#9aabc0');
        context.save();
        context.beginPath();
        context.arc(x, y, radius, 0, Math.PI * 2);
        context.fillStyle = gradient;
        context.fill();
        [[-.15, -.2, .14], [.2, -.05, .1], [-.05, .25, .12], [.28, .22, .08], [-.32, .08, .07]]
            .forEach(function (crater) {
                context.beginPath();
                context.arc(x + radius * crater[0], y + radius * crater[1], radius * crater[2], 0, Math.PI * 2);
                context.fillStyle = 'rgba(92, 112, 142, .28)';
                context.fill();
            });
        context.restore();
    }

    // 太阳 / 月亮各画一次成一张小图（留出光晕的边），之后只移动这张图
    function bodySprite(draw, radius, glow) {
        const half = Math.ceil(radius + glow * 1.6 + 2);
        const ratio = Math.min(window.devicePixelRatio || 1, 3);
        const canvas = document.createElement('canvas');
        canvas.className = 'blog-theme-sky-body';
        canvas.width = Math.ceil(half * 2 * ratio);
        canvas.height = canvas.width;
        canvas.style.width = half * 2 + 'px';
        canvas.style.height = half * 2 + 'px';
        const context = canvas.getContext('2d');
        if (context) {
            context.setTransform(ratio, 0, 0, ratio, 0, 0);
            draw(context, half, half, radius);
        }
        return {element: canvas, half: half};
    }

    function createStars() {
        return Array.from({length: 12}, function (_, index) {
            return {
                x: ((index * 37 + 17) % 101) / 101,
                y: ((index * 23 + 11) % 47) / 94,
                size: index % 4 === 0 ? 2.5 : 1.5
            };
        });
    }

    window.initBlogThemeCelestialToggle = function () {
        const toggles = Array.from(document.querySelectorAll('.blog-theme-toggle'));
        if (!toggles.length) return;

        const root = document.documentElement;
        const reducedMotion = window.matchMedia
            ? window.matchMedia('(prefers-reduced-motion: reduce)')
            : null;
        let transitionInProgress = false;

        injectStyle();

        function renderToggle() {
            const isDark = root.getAttribute('data-blog-theme') === 'dark';
            const label = isDark ? '切换到白天模式' : '切换到黑夜模式';
            toggles.forEach(function (toggle) {
                const icon = toggle.querySelector('.blog-theme-toggle-icon');
                const text = toggle.querySelector('.blog-theme-toggle-text');
                toggle.setAttribute('aria-label', label);
                toggle.setAttribute('title', label);
                toggle.setAttribute('aria-pressed', String(isDark));
                if (icon) {
                    icon.className = 'fa ' + (isDark ? 'fa-sun-o' : 'fa-moon-o') + ' blog-theme-toggle-icon';
                }
                if (text) text.textContent = isDark ? '白天' : '黑夜';
            });
        }

        function commitTheme(theme) {
            root.setAttribute('data-blog-theme', theme);
            try {
                window.localStorage.setItem(STORAGE_KEY, theme);
            } catch (ignored) {
                // The current page can still switch theme when storage is unavailable.
            }
            renderToggle();
        }

        function finish(sky) {
            if (sky && sky.parentNode) sky.parentNode.removeChild(sky);
            transitionInProgress = false;
            toggles.forEach(function (toggle) { toggle.removeAttribute('aria-busy'); });
            root.classList.remove('blog-theme-switching');
        }

        function animate(nextTheme) {
            const toDark = nextTheme === 'dark';
            const width = window.innerWidth;
            const height = window.innerHeight;
            const radius = Math.min(.09 * width, 60);

            const sky = document.createElement('div');
            sky.className = 'blog-theme-sky';
            sky.setAttribute('aria-hidden', 'true');
            const from = document.createElement('div');
            from.className = 'blog-theme-sky-layer';
            from.style.background = skyGradient(toDark ? DAY_STOPS : NIGHT_STOPS);
            const to = document.createElement('div');
            to.className = 'blog-theme-sky-layer';
            to.style.background = skyGradient(toDark ? NIGHT_STOPS : DAY_STOPS);
            const stars = document.createElement('div');
            stars.className = 'blog-theme-sky-stars';
            createStars().forEach(function (star) {
                const dot = document.createElement('i');
                dot.style.left = star.x * width + 'px';
                dot.style.top = star.y * height + 'px';
                dot.style.width = dot.style.height = star.size + 'px';
                stars.appendChild(dot);
            });
            const sun = bodySprite(drawSun, radius, radius * .55);
            const moon = bodySprite(drawMoon, radius * .9, 0);
            const leaving = toDark ? sun : moon;
            const entering = toDark ? moon : sun;
            sky.appendChild(from);
            sky.appendChild(to);
            sky.appendChild(stars);
            sky.appendChild(leaving.element);
            sky.appendChild(entering.element);

            // 按原来的缓动和弧线逐段算好关键帧，段内线性插值
            const skyFrames = [], starFrames = [], leavingFrames = [], enteringFrames = [];
            for (let step = 0; step <= STEPS; step += 1) {
                const offset = step / STEPS;
                const progress = easeInOutCubic(offset);
                const out = celestialPosition(.5 + .5 * progress, width, height);
                const into = celestialPosition(.5 * progress, width, height);
                skyFrames.push({opacity: progress, offset: offset});
                starFrames.push({opacity: toDark ? progress : 1 - progress, offset: offset});
                leavingFrames.push({
                    transform: 'translate(' + (out.x - leaving.half) + 'px,' + (out.y - leaving.half) + 'px)',
                    opacity: 1 - .92 * progress,
                    offset: offset
                });
                enteringFrames.push({
                    transform: 'translate(' + (into.x - entering.half) + 'px,' + (into.y - entering.half) + 'px)',
                    opacity: Math.min(1, 1.25 * progress),
                    offset: offset
                });
            }
            // 第一帧的样子先写进内联样式，动画开始前（或不支持时）画面也对
            to.style.opacity = '0';
            stars.style.opacity = toDark ? '0' : '1';
            leaving.element.style.transform = leavingFrames[0].transform;
            entering.element.style.transform = enteringFrames[0].transform;
            entering.element.style.opacity = '0';
            document.body.appendChild(sky);

            let committed = false;
            function commitOnce() {
                if (committed) return;
                committed = true;
                // 停页面动画、关过渡和换配色并在一次样式重算里
                root.classList.add('blog-theme-switching');
                commitTheme(nextTheme);
            }

            let animations, fadeOut;
            try {
                const timing = {duration: SKY_DURATION, easing: 'linear', fill: 'forwards'};
                fadeOut = sky.animate([
                    {opacity: 1, offset: 0},
                    {opacity: 1, offset: SKY_DURATION / TRANSITION_DURATION},
                    {opacity: 0, offset: 1}
                ], {duration: TRANSITION_DURATION, easing: 'linear', fill: 'forwards'});
                animations = [
                    to.animate(skyFrames, timing),
                    stars.animate(starFrames, timing),
                    leaving.element.animate(leavingFrames, timing),
                    entering.element.animate(enteringFrames, timing),
                    fadeOut
                ];
                animations.forEach(function (animation) { animation.pause(); });
            } catch (error) {
                commitOnce();
                finish(sky);
                return;
            }

            // 天空先静止出现；上屏后（rAF 之后的 setTimeout 在那一帧画完后执行）在它底下换配色，
            // 等换色那一帧也画完，日月再一起开始动。换色时整页重算样式、重绘（低端手机一两百毫秒），
            // 落在天空静止的这一小段里，运动全程不会碰上主线程的大活
            let started = false;
            function startMotion() {
                if (started) return;
                started = true;
                commitOnce();
                animations.forEach(function (animation) { animation.play(); });
            }
            window.requestAnimationFrame(function () {
                window.setTimeout(function () {
                    commitOnce();
                    window.requestAnimationFrame(function () {
                        window.requestAnimationFrame(startMotion);
                    });
                }, 0);
            });
            // 兜底：后台标签页里 rAF 不跑
            window.setTimeout(startMotion, 700);
            fadeOut.finished.then(function () {
                commitOnce();
                finish(sky);
            }, function () {
                commitOnce();
                finish(sky);
            });
        }

        toggles.forEach(function (toggle) {
            if (toggle.blogThemeInitialized) return;
            toggle.blogThemeInitialized = true;
            toggle.addEventListener('click', function () {
                if (transitionInProgress) return;
                const nextTheme = root.getAttribute('data-blog-theme') === 'dark' ? 'light' : 'dark';
                if (reducedMotion && reducedMotion.matches || typeof Element.prototype.animate !== 'function') {
                    commitTheme(nextTheme);
                    return;
                }
                transitionInProgress = true;
                toggles.forEach(function (button) { button.setAttribute('aria-busy', 'true'); });
                animate(nextTheme);
            });
        });

        renderToggle();
    };
})();
