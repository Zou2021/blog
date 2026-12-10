(function (window, document) {
    'use strict';

    var activeLocks = Object.create(null);
    var nextLockId = 1;
    var lockSnapshot = null;
    var restoreGeneration = 0;

    function currentScrollPosition() {
        if (lockSnapshot) {
            return {
                x: lockSnapshot.x,
                y: lockSnapshot.y
            };
        }
        var root = document.documentElement;
        var body = document.body;
        var scroller = document.scrollingElement;
        return {
            x: Math.max(
                window.pageXOffset || 0,
                root ? root.scrollLeft || 0 : 0,
                body ? body.scrollLeft || 0 : 0,
                scroller ? scroller.scrollLeft || 0 : 0),
            y: Math.max(
                window.pageYOffset || 0,
                root ? root.scrollTop || 0 : 0,
                body ? body.scrollTop || 0 : 0,
                scroller ? scroller.scrollTop || 0 : 0)
        };
    }

    function writeScrollPosition(position) {
        if (!position) {
            return;
        }
        var root = document.documentElement;
        var body = document.body;
        var rootBehavior = root ? root.style.scrollBehavior : '';
        var bodyBehavior = body ? body.style.scrollBehavior : '';
        if (root) {
            root.style.scrollBehavior = 'auto';
        }
        if (body) {
            body.style.scrollBehavior = 'auto';
        }
        window.scrollTo(position.x, position.y);
        if (root) {
            root.scrollLeft = position.x;
            root.scrollTop = position.y;
            root.style.scrollBehavior = rootBehavior;
        }
        if (body) {
            body.scrollLeft = position.x;
            body.scrollTop = position.y;
            body.style.scrollBehavior = bodyBehavior;
        }
    }

    function scheduleScrollRestore(position) {
        if (!position) {
            return;
        }
        restoreGeneration += 1;
        var generation = restoreGeneration;
        writeScrollPosition(position);
        window.requestAnimationFrame(function () {
            if (generation !== restoreGeneration || lockSnapshot) {
                return;
            }
            writeScrollPosition(position);
            window.requestAnimationFrame(function () {
                if (generation === restoreGeneration && !lockSnapshot) {
                    writeScrollPosition(position);
                }
            });
        });
        window.setTimeout(function () {
            if (generation === restoreGeneration && !lockSnapshot) {
                writeScrollPosition(position);
            }
        }, 120);
    }

    function isCompactViewport(maxWidth) {
        var width = maxWidth || 768;
        if (window.matchMedia) {
            if (window.matchMedia('(max-width: ' + width + 'px)').matches) {
                return true;
            }
            if (window.matchMedia('(pointer: coarse)').matches) {
                return true;
            }
        }
        return window.innerWidth <= width;
    }

    function acquire(owner) {
        var body = document.body;
        var root = document.documentElement;
        if (!body || !root) {
            return null;
        }
        restoreGeneration += 1;
        var token = 'air-scroll-lock-' + nextLockId;
        nextLockId += 1;
        activeLocks[token] = owner || 'overlay';
        if (lockSnapshot) {
            return token;
        }

        var position = currentScrollPosition();
        var computedBody = window.getComputedStyle
            ? window.getComputedStyle(body)
            : null;
        var scrollbarWidth = Math.max(
            0,
            (window.innerWidth || root.clientWidth) - root.clientWidth);
        var paddingRight = computedBody
            ? parseFloat(computedBody.paddingRight) || 0
            : 0;
        lockSnapshot = {
            x: position.x,
            y: position.y,
            bodyPosition: body.style.position,
            bodyTop: body.style.top,
            bodyLeft: body.style.left,
            bodyRight: body.style.right,
            bodyWidth: body.style.width,
            bodyOverflow: body.style.overflow,
            bodyPaddingRight: body.style.paddingRight,
            rootOverflow: root.style.overflow
        };
        body.style.position = 'fixed';
        body.style.top = (-position.y) + 'px';
        body.style.left = (-position.x) + 'px';
        body.style.right = '0';
        body.style.width = '100%';
        body.style.overflow = 'hidden';
        if (scrollbarWidth > 0) {
            body.style.paddingRight = (paddingRight + scrollbarWidth) + 'px';
        }
        root.style.overflow = 'hidden';
        body.classList.add('air-page-scroll-locked');
        return token;
    }

    function release(token) {
        if (!token || !activeLocks[token]) {
            return currentScrollPosition();
        }
        delete activeLocks[token];
        if (Object.keys(activeLocks).length || !lockSnapshot) {
            return currentScrollPosition();
        }

        var snapshot = lockSnapshot;
        var body = document.body;
        var root = document.documentElement;
        lockSnapshot = null;
        if (body) {
            body.style.position = snapshot.bodyPosition;
            body.style.top = snapshot.bodyTop;
            body.style.left = snapshot.bodyLeft;
            body.style.right = snapshot.bodyRight;
            body.style.width = snapshot.bodyWidth;
            body.style.overflow = snapshot.bodyOverflow;
            body.style.paddingRight = snapshot.bodyPaddingRight;
            body.classList.remove('air-page-scroll-locked');
        }
        if (root) {
            root.style.overflow = snapshot.rootOverflow;
        }
        var position = {x: snapshot.x, y: snapshot.y};
        scheduleScrollRestore(position);
        return position;
    }

    function focusWithoutScrolling(element, position) {
        if (!element || !element.isConnected) {
            return;
        }
        var stablePosition = position || currentScrollPosition();
        try {
            element.focus({preventScroll: true});
        } catch (ignored) {
            element.focus();
        }
        if (!lockSnapshot) {
            scheduleScrollRestore(stablePosition);
        }
    }

    window.PageScrollStability = {
        capture: currentScrollPosition,
        restore: scheduleScrollRestore,
        focusWithoutScrolling: focusWithoutScrolling,
        isCompactViewport: isCompactViewport,
        acquire: acquire,
        release: release
    };
}(window, document));
