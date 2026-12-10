// 五套新主题（纸墨 / 画报 / 格致 / 星河 / 流萤）共用的主题壳子行为，各主题脚本（/js/themes/<主题>.js）只写自己独有的部分。
// 2026-10-08 从五份几乎一样的拷贝合并而来：
//   - 页面就绪后：代码块高亮（「在一起」计时由 love-timer.js 自己启动）
//   - ThemeKit.forward(selector, targetId, before)：主题自己的搜索 / 明暗按钮转发给原来的 #search-trigger、#blog-theme-toggle
//     （site-header.js 绑定在它们身上，含过渡动画与本地记忆）
//   - ThemeKit.mobileNav(options)：手机菜单的开合、遮罩、Esc、点外面 / 点条目收起、焦点移出收起、拉宽到桌面收起
//   - ThemeKit.scrollClass(el, className, threshold)：顶栏滚动后收细 / 变实
//   - ThemeKit.dropBrokenImages(selector, remove)：封面图加载失败（防盗链、图片被删）就撤掉，懒加载的封面加载好再淡入
(function () {
    function onReady(fn) {
        if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', fn); else fn();
    }

    function each(selector, fn) {
        Array.prototype.forEach.call(document.querySelectorAll(selector), fn);
    }

    function forward(selector, targetId, before) {
        each(selector, function (btn) {
            btn.addEventListener('click', function () {
                if (before) before();
                var real = document.getElementById(targetId);
                if (real) real.click();
            });
        });
    }

    // options：
    //   toggle      汉堡按钮
    //   openClass   打开时加在 body 上的类
    //   firstItem   键盘（回车 / 空格，click 的 detail 为 0）打开时把焦点移过去的第一项（选择器）
    //   focusBoxes  焦点移出这些容器就收起（菜单在顶栏外的主题要把抽屉也算进来）
    //   inside      点在这些区域里不收起（选择器），但点到里面的 links 选择器（导航条目）要收起
    //   links       导航条目的选择器
    //   closeButtons 抽屉里的关闭按钮（选择器），点了收起并把焦点还给汉堡按钮
    //   breakpoint  窗口拉宽到超过这个宽度（桌面布局）时收起
    //   stopToggleClick 汉堡按钮的 click 不再冒泡（按钮不在 inside 区域里时，免得 document 上的监听刚打开就收起）
    function mobileNav(options) {
        var toggle = options.toggle;
        if (!toggle) return null;
        // 遮罩要自己挂点击：iPhone（WebKit）上点没有点击监听的普通元素只发触摸事件、不合成 click，
        // 光靠 document 上的监听收不到，点菜单外面关不掉
        var scrim = document.createElement('div');
        scrim.className = 'nav-scrim';
        scrim.setAttribute('aria-hidden', 'true');
        document.body.appendChild(scrim);
        var isOpen = function () { return document.body.classList.contains(options.openClass); };
        var setOpen = function (open) {
            document.body.classList.toggle(options.openClass, open);
            toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
            scrim.classList.toggle('is-open', open);
        };
        // 键盘：用回车 / 空格打开时焦点移到第一项（点按的 detail 不为 0，焦点不动）
        toggle.addEventListener('click', function (e) {
            if (options.stopToggleClick) e.stopPropagation();
            var open = !isOpen();
            setOpen(open);
            var first = open && e.detail === 0 && document.querySelector(options.firstItem);
            if (first) first.focus();
        });
        // 用 Tab 把焦点移出菜单时收起
        var boxes = (options.focusBoxes || []).filter(Boolean);
        var keeps = function (el) { return boxes.some(function (box) { return box.contains(el); }); };
        boxes.forEach(function (box) {
            box.addEventListener('focusout', function (e) {
                if (isOpen() && e.relatedTarget && !keeps(e.relatedTarget)) setOpen(false);
            });
        });
        scrim.addEventListener('click', function () { setOpen(false); });
        document.addEventListener('blog:navigation-same-page', function(){setOpen(false);});
        document.addEventListener('blog:navigation-recover', function(){setOpen(false);});
        document.addEventListener('keydown', function (e) {
            if (e.key === 'Escape' && isOpen()) { setOpen(false); toggle.focus(); }
        });
        document.addEventListener('click', function (e) {
            if (!isOpen()) return;
            if (!e.target.closest(options.inside) || e.target.closest(options.links)) setOpen(false);
            else if (options.closeButtons && e.target.closest(options.closeButtons)) { setOpen(false); toggle.focus(); }
        });
        if (window.matchMedia && options.breakpoint) {
            var narrow = window.matchMedia('(max-width: ' + options.breakpoint + 'px)');
            var onChange = function (e) { if (!e.matches) setOpen(false); };
            if (narrow.addEventListener) narrow.addEventListener('change', onChange); else if (narrow.addListener) narrow.addListener(onChange);
        }
        return {isOpen: isOpen, setOpen: setOpen};
    }

    // 滚过 threshold 像素就给 el 加 className（顶栏收细、变实）。窄屏下 body 才是滚动容器，window 和 body 的滚动都要听
    function scrollClass(el, className, threshold) {
        if (!el) return;
        var pending = false;
        var apply = function () {
            pending = false;
            var y = window.pageYOffset || document.documentElement.scrollTop || document.body.scrollTop || 0;
            el.classList.toggle(className, y > threshold);
        };
        var schedule = function () {
            if (pending) return;
            pending = true;
            window.requestAnimationFrame(apply);
        };
        window.addEventListener('scroll', schedule, { passive: true });
        document.body.addEventListener('scroll', schedule, { passive: true });
        window.addEventListener('pageshow', schedule);
        apply();
    }

    // remove(img)：怎么撤（只撤图片 / 撤掉整个封面块），由主题决定露出什么
    function dropBrokenImages(selector, remove) {
        each(selector, function (img) {
            var drop = function () { remove(img); };
            if (img.complete && img.naturalWidth === 0 && img.currentSrc) drop();
            img.addEventListener('error', drop);
            // 懒加载、还没加载完的封面加载好再淡入（样式见 components.css 的 .img-fade）
            if (img.loading === 'lazy' && !img.complete) {
                img.classList.add('img-fade');
                img.addEventListener('load', function () { img.classList.add('is-loaded'); }, { once: true });
            }
        });
    }

    onReady(function () {
        // 云笺靠 InstantClick 的回调触发高亮；新主题不用 InstantClick，页面就绪时直接高亮一遍
        // 站点的 highlight.js 是 v9.9（云笺还在用 highlightBlock），没有 v11 的 highlightElement：两个都认，否则新主题里一块都不高亮
        var highlight = window.hljs && (window.hljs.highlightElement || window.hljs.highlightBlock);
        if (typeof highlight === 'function') {
            each('pre code', function (block) {
                if (!block.classList.contains('hljs')) highlight.call(window.hljs, block);
            });
        }
    });

    window.ThemeKit = {onReady: onReady, each: each, forward: forward, mobileNav: mobileNav, scrollClass: scrollClass, dropBrokenImages: dropBrokenImages};
})();
