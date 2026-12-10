(function (window, document) {
    "use strict";

    var DEFAULT_WAIT_TIMEOUT_MS = 8000;
    var SETTLE_TICK_MS = 60;
    var SETTLE_TIMEOUT_MS = 1600;
    var SETTLE_GRACE_MS = 300;

    // 每次 locate 加一。停稳后的校正只认最新一次 locate：深链曾先滚到父评论、
    // 再滚到楼中楼回复，父评论那次的校正等两段滚动都停下后才触发，把页面又拉回父评论。
    var locateGeneration = 0;
    // 用户最近一次自己动手（滚轮、触摸、按键）的时间。定位开始后用户接管了，就不再校正。
    var lastUserIntentAt = 0;

    ["wheel", "touchstart", "keydown"].forEach(function (type) {
        window.addEventListener(type, function () {
            lastUserIntentAt = Date.now();
        }, {passive: true, capture: true});
    });

    function prefersReducedMotion() {
        return !!(window.matchMedia
            && window.matchMedia("(prefers-reduced-motion: reduce)").matches);
    }

    function getHeaderOffset() {
        var header = document.getElementById("header");
        var gap = window.innerWidth <= 768 ? 10 : 14;
        if (!header || !window.getComputedStyle) {
            return gap;
        }

        var style = window.getComputedStyle(header);
        var fixed = style.position === "fixed" || style.position === "sticky";
        return (fixed ? header.offsetHeight : 0) + gap;
    }

    function findScrollContainer(element) {
        var node = element ? element.parentElement : null;
        while (node && node !== document.body && node !== document.documentElement) {
            var style = window.getComputedStyle ? window.getComputedStyle(node) : null;
            var overflowY = style ? style.overflowY : "";
            if (/(auto|scroll|overlay)/.test(overflowY)
                && node.scrollHeight > node.clientHeight + 1) {
                return node;
            }
            node = node.parentElement;
        }
        return documentScroller();
    }

    /**
     * html 和 body 谁是真正的滚动容器，要看运行时。
     *
     * <p>窄屏下 .airjournal-page 的 overflow-x: clip 让 body 成了自己的滚动容器，
     * 这时 html 滚不动，window.scrollTo 和 documentElement.scrollTop 全是空操作；
     * 宽屏下则相反。只认「实际能滚的那个」，不写死。</p>
     */
    function documentScroller() {
        var root = document.scrollingElement || document.documentElement;
        if (root && root.scrollHeight > root.clientHeight + 1) {
            return root;
        }
        var body = document.body;
        if (body && body.scrollHeight > body.clientHeight + 1) {
            return body;
        }
        return root;
    }

    function releaseInputFocus() {
        var active = document.activeElement;
        if (!active || active === document.body || typeof active.blur !== "function") {
            return;
        }
        var tagName = (active.tagName || "").toLowerCase();
        if (active.isContentEditable
            || tagName === "input"
            || tagName === "textarea"
            || tagName === "select") {
            active.blur();
        }
    }

    function correctTargetPosition(element, smooth) {
        if (!element || !element.isConnected) {
            return;
        }
        var scroller = findScrollContainer(element);
        var rootScroller = isRootScroller(scroller);
        var elementRect = element.getBoundingClientRect();
        var delta;

        if (rootScroller) {
            delta = elementRect.top - desiredViewportTop(element);
        } else {
            var scrollerRect = scroller.getBoundingClientRect();
            var scrollerStyle = window.getComputedStyle
                ? window.getComputedStyle(scroller)
                : null;
            var paddingTop = scrollerStyle
                ? (parseFloat(scrollerStyle.paddingTop) || 0)
                : 0;
            var contentTop = scrollerRect.top + scroller.clientTop + paddingTop;
            var centreGap = Math.max(0, (scroller.clientHeight - elementRect.height) / 2);
            delta = elementRect.top - contentTop - centreGap;
        }

        // 阈值放到 3px：实测目标被 sticky 顶栏压住时 delta 常在 10~25px，
        // 原来的 5px 虽然也会触发，但配合"停稳后只校正一次"仍可能被后到的
        // 图片重新推偏，这里收紧一点，配合调用方的漂移复查一起兜住。
        if (Math.abs(delta) <= 3) {
            return;
        }

        var behavior = smooth && Math.abs(delta) > 24 ? "smooth" : "auto";
        if (rootScroller) {
            try {
                window.scrollBy({top: delta, left: 0, behavior: behavior});
            } catch (ignored) {
                window.scrollBy(0, delta);
            }
        } else {
            scrollTo(scroller, scroller.scrollTop + delta, behavior);
        }
    }

    /**
     * 目标在视口里应该停的纵向位置：尽量垂直居中，这样最显眼。
     *
     * <p>元素比可用高度还高时不能硬居中——那会把开头推出屏幕外，
     * 这时退回顶栏正下方，保证从第一行开始看得到。</p>
     *
     * <p>定位、停稳后校正、调用方的漂移复查都取这一个值，避免三处各算一套。</p>
     */
    function desiredViewportTop(element) {
        var headerOffset = getHeaderOffset();
        var viewportHeight = window.innerHeight
                || document.documentElement.clientHeight
                || 0;
        var available = viewportHeight - headerOffset;
        if (available <= 0) {
            return headerOffset;
        }
        var elementHeight = element.getBoundingClientRect().height;
        if (elementHeight >= available) {
            return headerOffset;
        }
        return headerOffset + (available - elementHeight) / 2;
    }

    /** 目标应该停在的绝对滚动位置。 */
    function targetScrollTop(element, scroller) {
        var rootScroller = isRootScroller(scroller);
        if (rootScroller) {
            var pageTop = window.pageYOffset || document.documentElement.scrollTop || 0;
            return Math.max(0,
                    element.getBoundingClientRect().top + pageTop - desiredViewportTop(element));
        }
        var scrollerStyle = window.getComputedStyle ? window.getComputedStyle(scroller) : null;
        var paddingTop = scrollerStyle ? (parseFloat(scrollerStyle.paddingTop) || 0) : 0;
        var contentTop = scroller.getBoundingClientRect().top + scroller.clientTop + paddingTop;
        var centreGap = Math.max(0,
                (scroller.clientHeight - element.getBoundingClientRect().height) / 2);
        return Math.max(0, element.getBoundingClientRect().top - contentTop
                + scroller.scrollTop - centreGap);
    }

    // 只有 window 真正驱动的那个才能走 window.scrollTo。body 自己当滚动容器时
    // 不算——那种情况下 window.scrollTo 滚的是滚不动的 html。
    function isRootScroller(scroller) {
        return scroller === document.documentElement
            || scroller === document.scrollingElement;
    }

    function scrollTo(scroller, top, behavior) {
        if (isRootScroller(scroller)) {
            try {
                window.scrollTo({top: top, left: 0, behavior: behavior});
            } catch (ignored) {
                window.scrollTo(0, top);
            }
            return;
        }
        // body 自己当滚动容器时，Chrome 把 body.scrollTo() 当成视口滚动来处理，
        // 而视口（html）这时滚不动，于是静默失败——不抛异常，下面的 catch 接不住。
        // scrollTop 赋值才真正写进 body 的滚动盒。赋值同样遵循 scroll-behavior，
        // 所以平滑交给 CSS（airjournal.css 里 body 已声明 smooth），
        // 只有明确要求 auto 时才临时压掉。
        if (scroller === document.body) {
            if (behavior === "smooth") {
                scroller.scrollTop = top;
                return;
            }
            var previous = scroller.style.scrollBehavior;
            scroller.style.scrollBehavior = "auto";
            scroller.scrollTop = top;
            scroller.style.scrollBehavior = previous;
            return;
        }

        try {
            scroller.scrollTo({top: top, left: 0, behavior: behavior});
        } catch (ignored) {
            scroller.scrollTop = top;
        }
    }

    function currentScrollTop(scroller) {
        return isRootScroller(scroller)
            ? (window.pageYOffset || document.documentElement.scrollTop || 0)
            : scroller.scrollTop;
    }

    /**
     * 等这次平滑滚动真正停下来再回调。
     *
     * <p>原来的做法是在 140/380/760ms 上定时用 behavior:"auto" 强行校正，
     * 而平滑滚动通常要 300~800ms，校正等于在动画中途把页面拽走，既产生顿挫
     * 也可能停错位置。这里改成连续几帧位置不再变化才算停稳。</p>
     */
    function whenScrollSettles(scroller, expectedTop, callback) {
        var lastTop = currentScrollTop(scroller);
        var stableFrames = 0;
        var elapsed = 0;
        var moved = false;
        var timer = window.setInterval(function () {
            var top = currentScrollTop(scroller);
            elapsed += SETTLE_TICK_MS;
            if (Math.abs(top - lastTop) >= 1) {
                moved = true;
                stableFrames = 0;
            } else {
                stableFrames++;
            }
            lastTop = top;

            // 浏览器可能延迟一两帧才真正开始平滑滚动。没观察到位移之前不能算停稳，
            // 否则会在动画刚起步时就去校正，重现我们要消除的那种拉扯。
            // 宽限期内一直没动，也只有"本来就停在目标上"才算不需要滚动：页面刚加载、
            // 主线程忙时，长距离的平滑滚动 300ms 内可能还没起步（实测深链滚 1.8 万像素时如此），
            // 这时提前校正就是再下一道长距离滚动指令。
            var atTarget = Math.abs(top - expectedTop) <= 2;
            var settled = moved ? stableFrames >= 3 : (elapsed >= SETTLE_GRACE_MS && atTarget);
            if (settled || elapsed >= SETTLE_TIMEOUT_MS) {
                window.clearInterval(timer);
                callback();
            }
        }, SETTLE_TICK_MS);
    }

    function locate(element, options) {
        if (!element || !element.isConnected) {
            return false;
        }

        var settings = options || {};
        releaseInputFocus();
        var smooth = !prefersReducedMotion() && settings.behavior !== "auto";
        var scroller = findScrollContainer(element);
        var generation = ++locateGeneration;
        var startedAt = Date.now();
        var top = targetScrollTop(element, scroller);

        scrollTo(scroller, top, smooth ? "smooth" : "auto");

        if (window.CommentLocatePulse) {
            window.CommentLocatePulse.show(element);
        }

        // 滚动停稳后再校正一次。图片和字体late load 会让位置漂移，
        // 这时候元素已经在视口里，用平滑补正几十像素不会有顿挫感。
        // 期间有了更新的 locate，或用户自己动手滚了，这次校正就作废。
        whenScrollSettles(scroller, top, function () {
            if (generation !== locateGeneration || lastUserIntentAt > startedAt) {
                return;
            }
            correctTargetPosition(element, smooth);
        });
        return true;
    }

    function waitForComment(commentId, callback, options) {
        var id = "comment-" + commentId;
        var settings = options || {};
        var timeoutMs = settings.timeoutMs || DEFAULT_WAIT_TIMEOUT_MS;
        var finished = false;
        var observer = null;
        var timeout = null;

        function cleanup() {
            if (observer) {
                observer.disconnect();
                observer = null;
            }
            if (timeout) {
                window.clearTimeout(timeout);
                timeout = null;
            }
        }

        function resolveIfPresent() {
            if (finished) {
                return true;
            }
            var element = document.getElementById(id);
            if (!element) {
                return false;
            }
            finished = true;
            cleanup();
            callback(element);
            return true;
        }

        if (resolveIfPresent()) {
            return function () {};
        }

        var root = settings.root
            || document.getElementById("comment-container")
            || document.body;
        if (window.MutationObserver && root) {
            observer = new MutationObserver(resolveIfPresent);
            observer.observe(root, {childList: true, subtree: true});
        }

        timeout = window.setTimeout(function () {
            if (finished) {
                return;
            }
            finished = true;
            cleanup();
            if (typeof settings.onTimeout === "function") {
                settings.onTimeout();
            }
        }, timeoutMs);

        return function () {
            finished = true;
            cleanup();
        };
    }

    window.CommentSubmitNavigation = {
        getHeaderOffset: getHeaderOffset,
        desiredViewportTop: desiredViewportTop,
        locate: locate,
        waitForComment: waitForComment
    };
}(window, document));
