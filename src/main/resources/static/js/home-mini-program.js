(function (window, document) {
    'use strict';

    var trigger = document.getElementById('home-mini-program-trigger');
    var overlay = document.getElementById('home-mini-program-dialog');
    var panel = overlay ? overlay.querySelector('.home-mini-program-panel') : null;
    var closeButtons = overlay ? overlay.querySelectorAll('[data-mini-program-close]') : [];
    // 小程序码 90KB，弹窗用 visibility 藏着，loading="lazy" 拦不住，以前每次进首页都白下一张。
    // 模板里只写 data-src，指到入口上或打开弹窗时才真正去取。
    var codeImage = overlay ? overlay.querySelector('img[data-src]') : null;
    var scrollLock = null;
    var pagePosition = null;
    var fallbackBodyOverflow = '';

    if (!trigger || !overlay || !panel) {
        return;
    }

    function capturePosition() {
        if (window.PageScrollStability) {
            return window.PageScrollStability.capture();
        }
        return {
            x: window.pageXOffset || 0,
            y: window.pageYOffset || 0
        };
    }

    function lockPage() {
        pagePosition = capturePosition();
        if (window.PageScrollStability) {
            scrollLock = window.PageScrollStability.acquire('home-mini-program');
            return;
        }
        fallbackBodyOverflow = document.body.style.overflow;
        document.body.style.overflow = 'hidden';
    }

    function unlockPage() {
        var stablePosition = pagePosition;
        if (window.PageScrollStability && scrollLock) {
            stablePosition = window.PageScrollStability.release(scrollLock) || stablePosition;
        } else {
            document.body.style.overflow = fallbackBodyOverflow;
            if (stablePosition) {
                window.scrollTo(stablePosition.x, stablePosition.y);
            }
        }
        scrollLock = null;
        pagePosition = null;
        return stablePosition;
    }

    function focusWithoutScrolling(element, position) {
        if (!element) {
            return;
        }
        if (window.PageScrollStability) {
            window.PageScrollStability.focusWithoutScrolling(element, position);
            return;
        }
        try {
            element.focus({preventScroll: true});
        } catch (ignored) {
            element.focus();
        }
    }

    function loadCodeImage() {
        if (codeImage && !codeImage.getAttribute('src')) {
            codeImage.setAttribute('src', codeImage.getAttribute('data-src'));
        }
    }

    function openDialog() {
        if (overlay.classList.contains('is-open')) {
            return;
        }
        loadCodeImage();
        lockPage();
        overlay.classList.add('is-open');
        overlay.setAttribute('aria-hidden', 'false');
        trigger.setAttribute('aria-expanded', 'true');
        document.body.classList.add('home-mini-program-open');
        focusWithoutScrolling(closeButtons[0], pagePosition);
    }

    function closeDialog() {
        if (!overlay.classList.contains('is-open') && !scrollLock) {
            return;
        }
        overlay.classList.remove('is-open');
        overlay.setAttribute('aria-hidden', 'true');
        trigger.setAttribute('aria-expanded', 'false');
        document.body.classList.remove('home-mini-program-open');
        var stablePosition = unlockPage();
        focusWithoutScrolling(trigger, stablePosition);
    }

    function getFocusableElements() {
        return Array.prototype.slice.call(
            panel.querySelectorAll('button:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])')
        );
    }

    trigger.addEventListener('click', openDialog);
    trigger.addEventListener('pointerenter', loadCodeImage);
    trigger.addEventListener('focus', loadCodeImage);

    Array.prototype.forEach.call(closeButtons, function (button) {
        button.addEventListener('click', closeDialog);
    });

    overlay.addEventListener('click', function (event) {
        if (event.target === overlay) {
            closeDialog();
        }
    });

    document.addEventListener('keydown', function (event) {
        if (!overlay.classList.contains('is-open')) {
            return;
        }
        if (event.key === 'Escape') {
            event.preventDefault();
            closeDialog();
            return;
        }
        if (event.key !== 'Tab') {
            return;
        }
        var focusable = getFocusableElements();
        if (!focusable.length) {
            event.preventDefault();
            return;
        }
        var first = focusable[0];
        var last = focusable[focusable.length - 1];
        if (event.shiftKey && document.activeElement === first) {
            event.preventDefault();
            last.focus();
        } else if (!event.shiftKey && document.activeElement === last) {
            event.preventDefault();
            first.focus();
        }
    });
}(window, document));
