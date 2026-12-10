(function (window, document) {
    'use strict';

    var API_URL = '/api/stickers';
    var STICKER_BASE = 'https://www.dogetu.com/dogetu/images/emo_d/';
    var STICKER_PATH = /^\/(?:data\/doutula|dogetu\/images\/emo_d)\/([0-9a-f]{32}\.(?:jpe?g|png|gif|webp))$/i;
    var ATOMIC_IMAGE_SELECTOR =
        'img[data-emoji], img[data-comment-image="sticker"]';
    var STICKER_STYLE =
        'max-width: 200px; border-radius: 8px; margin: 10px 0;';
    var requestCache = Object.create(null);
    var pickerStates = [];
    var globalPickerEventsAttached = false;
    var pickerObserver = null;
    var MOBILE_BREAKPOINT = 640;

    /*
     * 面板的交互约定（2026-09-23 重做）：
     *   - 电脑：浮层挂到 body 上按按钮位置 fixed 定位，固定 400×440，放不下就翻到上方，
     *     跟随页面滚动；按钮滚出视口就收起。选一张不关，可以连续选。
     *   - 手机（窄屏或粗指针）：底部抽屉 + 遮罩，锁页面滚动；软键盘弹出时跟着
     *     visualViewport 抬高、变矮。选一张就关，因为抽屉挡住了输入框。
     *   - 主评论框与回复弹窗走同一套，不再区分 portal 与否。
     *   - 分类用一排快捷词（最近用过 / 最新 / 常用关键词），列表滚到底自动加载下一页。
     *   - 表情包和照片合计最多 4 张（与 AI 审核上限一致），满了整格置灰并提示。
     */
    var PANEL_WIDTH = 400;
    var PANEL_HEIGHT = 440;
    var MIN_COMFORT_HEIGHT = 300;
    var MAX_IMAGES = 4;
    var RECENT_KEY = 'comment-sticker-recent';
    var RECENT_LIMIT = 24;
    var QUICK_KEYWORDS = ['哈哈', '猫', '狗', '无语', '震惊', '加油', '谢谢', '晚安'];

    function isMobilePickerViewport() {
        if (window.matchMedia) {
            if (window.matchMedia('(max-width: 640px)').matches) {
                return true;
            }
            if (window.matchMedia('(pointer: coarse)').matches) {
                return true;
            }
        }
        return window.innerWidth <= MOBILE_BREAKPOINT;
    }

    function pageScrollStability() {
        return window.PageScrollStability || null;
    }

    function capturePagePosition() {
        var stability = pageScrollStability();
        if (stability && typeof stability.capture === 'function') {
            return stability.capture();
        }
        return {
            x: window.pageXOffset || 0,
            y: window.pageYOffset || 0
        };
    }

    function focusWithoutPageScroll(element, position) {
        if (!element || !element.isConnected) {
            return;
        }
        var stability = pageScrollStability();
        if (stability
            && typeof stability.focusWithoutScrolling === 'function') {
            stability.focusWithoutScrolling(element, position);
            return;
        }
        try {
            element.focus({preventScroll: true});
        } catch (ignored) {
            element.focus();
            if (position) {
                window.scrollTo(position.x, position.y);
            }
        }
    }

    function normalizeStickerUrl(value) {
        if (!value) {
            return '';
        }
        try {
            var parsed = new URL(String(value), window.location.origin);
            if (parsed.protocol !== 'https:'
                || parsed.hostname.toLowerCase() !== 'www.dogetu.com'
                || parsed.username
                || parsed.password
                || (parsed.port && parsed.port !== '443')
                || parsed.search
                || parsed.hash) {
                return '';
            }
            var file = STICKER_PATH.exec(parsed.pathname);
            return file ? STICKER_BASE + file[1].toLowerCase() : '';
        } catch (error) {
            return '';
        }
    }

    function escapeAttribute(value) {
        return String(value)
            .replace(/&/g, '&amp;')
            .replace(/"/g, '&quot;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;');
    }

    function stickerMarkup(url) {
        var normalized = normalizeStickerUrl(url);
        if (!normalized) {
            return '';
        }
        return '<img src="' + escapeAttribute(normalized)
            + '" style="' + STICKER_STYLE + '"/>';
    }

    function buildStickerToken(url) {
        var sticker = getStickerFileParts(url);
        if (!sticker) {
            return '';
        }
        return '[:sticker:' + sticker.id + ':' + sticker.ext + ':]';
    }

    function stickerUrlFromToken(id, ext) {
        return normalizeStickerUrl(STICKER_BASE + id + '.' + ext);
    }

    function getStickerFileParts(url) {
        var normalized = normalizeStickerUrl(url);
        if (!normalized) {
            return null;
        }
        var lastSlash = normalized.lastIndexOf('/');
        var filename = lastSlash >= 0
            ? normalized.slice(lastSlash + 1)
            : normalized;
        var dotIndex = filename.lastIndexOf('.');
        if (dotIndex <= 0) {
            return null;
        }
        var id = filename.slice(0, dotIndex).toLowerCase();
        var ext = filename.slice(dotIndex + 1).toLowerCase();
        if (!/^[0-9a-f]{32}$/.test(id) || !/^[a-z]{3,4}$/.test(ext)) {
            return null;
        }
        return {
            id: id,
            ext: ext
        };
    }

    function outputEndsWithNewline(output) {
        if (!output.length) {
            return false;
        }
        var lastPart = output[output.length - 1];
        return lastPart.charAt(lastPart.length - 1) === '\n';
    }

    function appendStructuralNewline(output) {
        if (output.length && !outputEndsWithNewline(output)) {
            output.push('\n');
        }
    }

    function serializeNode(node, output) {
        if (node.nodeType === 3) {
            output.push(
                (node.nodeValue || '')
                    .replace(/\u200B/g, '')
                    .replace(/\r\n?/g, '\n'));
            return;
        }
        if (node.nodeType !== 1) {
            return;
        }

        var element = node;
        var tagName = element.tagName.toUpperCase();
        if (tagName === 'BR') {
            output.push('\n');
            return;
        }
        if (tagName === 'IMG') {
            var emojiName = element.getAttribute('data-emoji');
            if (emojiName && /^[a-zA-Z0-9_@-]+$/.test(emojiName)) {
                output.push('[:' + emojiName + ':]');
                return;
            }
            if (element.getAttribute('data-comment-image') === 'sticker') {
                output.push(stickerMarkup(
                    element.getAttribute('data-source-url')
                    || element.getAttribute('src')));
            }
            return;
        }

        var isBlock = /^(DIV|P|LI)$/.test(tagName);
        if (isBlock) {
            appendStructuralNewline(output);
        }
        Array.prototype.forEach.call(element.childNodes, function (child) {
            serializeNode(child, output);
        });
        if (isBlock) {
            appendStructuralNewline(output);
        }
    }

    function serializeEditor(editor) {
        if (!editor) {
            return '';
        }
        var output = [];
        Array.prototype.forEach.call(editor.childNodes, function (child) {
            serializeNode(child, output);
        });
        var text = output.join('')
            .replace(/\u200B/g, '')
            .replace(/\r\n?/g, '\n')
            .replace(/^\n+/, '')
            .replace(/\n+$/, '')
            .replace(/\n{3,}/g, '\n\n');
        // 「图片」按钮传好的照片不在输入框里，统一追加在留言末尾（见 comment-photo-upload.js）
        var photos = window.CommentPhotoUpload
            && typeof window.CommentPhotoUpload.markupFor === 'function'
            ? window.CommentPhotoUpload.markupFor(editor)
            : '';
        if (!photos) {
            return text;
        }
        return text ? text + '\n' + photos : photos;
    }

    function isAtomicImage(node) {
        return node
            && node.nodeType === 1
            && node.matches
            && node.matches(ATOMIC_IMAGE_SELECTOR);
    }

    function atomicImageAncestor(node, editor) {
        var element = node && node.nodeType === 1
            ? node
            : node && node.parentElement;
        if (!element || !element.closest) {
            return null;
        }
        var image = element.closest(ATOMIC_IMAGE_SELECTOR);
        return image && editor.contains(image) ? image : null;
    }

    function isOnlyCaretPadding(node) {
        return node
            && node.nodeType === 3
            && (node.nodeValue || '').replace(/\u200B/g, '') === '';
    }

    function deepestNode(node, direction) {
        var current = node;
        while (current
            && current.nodeType === 1
            && !isAtomicImage(current)
            && current.childNodes.length) {
            current = direction === 'backward'
                ? current.lastChild
                : current.firstChild;
        }
        return current;
    }

    function siblingAcrossAncestors(node, direction, editor) {
        var current = node;
        while (current && current !== editor) {
            var sibling = direction === 'backward'
                ? current.previousSibling
                : current.nextSibling;
            if (sibling) {
                return deepestNode(sibling, direction);
            }
            current = current.parentNode;
        }
        return null;
    }

    function adjacentNode(range, direction, editor) {
        var container = range.startContainer;
        var offset = range.startOffset;
        var candidate = null;

        if (container.nodeType === 3) {
            var value = container.nodeValue || '';
            var relevant = direction === 'backward'
                ? value.slice(0, offset)
                : value.slice(offset);
            if (relevant.replace(/\u200B/g, '') !== '') {
                return null;
            }
            candidate = siblingAcrossAncestors(container, direction, editor);
        } else if (container.nodeType === 1) {
            var childIndex = direction === 'backward' ? offset - 1 : offset;
            if (childIndex >= 0 && childIndex < container.childNodes.length) {
                candidate = deepestNode(
                    container.childNodes[childIndex],
                    direction);
            } else {
                candidate = siblingAcrossAncestors(
                    container,
                    direction,
                    editor);
            }
        }

        while (candidate && isOnlyCaretPadding(candidate)) {
            candidate = siblingAcrossAncestors(candidate, direction, editor);
        }
        return candidate;
    }

    function rangeIntersectsNode(range, node) {
        var nodeRange = document.createRange();
        nodeRange.selectNode(node);
        return range.compareBoundaryPoints(
            window.Range.START_TO_END,
            nodeRange) > 0
            && range.compareBoundaryPoints(
                window.Range.END_TO_START,
                nodeRange) < 0;
    }

    function setCaret(range) {
        var selection = window.getSelection();
        selection.removeAllRanges();
        selection.addRange(range);
    }

    function removeNearbyCaretPadding(node) {
        [node.previousSibling, node.nextSibling].forEach(function (sibling) {
            if (isOnlyCaretPadding(sibling)) {
                sibling.remove();
            }
        });
    }

    function deleteSelectedAtomicImages(range, editor) {
        var images = Array.prototype.filter.call(
            editor.querySelectorAll(ATOMIC_IMAGE_SELECTOR),
            function (image) {
                return rangeIntersectsNode(range, image);
            });
        if (!images.length) {
            return false;
        }

        var expanded = range.cloneRange();
        images.forEach(function (image) {
            var imageRange = document.createRange();
            imageRange.selectNode(image);
            if (expanded.compareBoundaryPoints(
                window.Range.START_TO_START,
                imageRange) > 0) {
                expanded.setStartBefore(image);
            }
            if (expanded.compareBoundaryPoints(
                window.Range.END_TO_END,
                imageRange) < 0) {
                expanded.setEndAfter(image);
            }
        });
        expanded.deleteContents();
        expanded.collapse(true);
        setCaret(expanded);
        editor.normalize();
        return true;
    }

    function deleteAdjacentAtomicImage(range, direction, editor) {
        var image = atomicImageAncestor(range.startContainer, editor)
            || adjacentNode(range, direction, editor);
        if (!isAtomicImage(image)) {
            return false;
        }
        var parent = image.parentNode;
        var caretRange = document.createRange();
        if (direction === 'backward') {
            caretRange.setStartBefore(image);
        } else {
            caretRange.setStartAfter(image);
        }
        caretRange.collapse(true);
        removeNearbyCaretPadding(image);
        image.remove();
        if (parent && parent.isConnected) {
            setCaret(caretRange);
            parent.normalize();
        }
        return true;
    }

    function handleAtomicDeletion(editor, direction) {
        var selection = window.getSelection();
        if (!selection || !selection.rangeCount) {
            return false;
        }
        var range = selection.getRangeAt(0);
        if (!editor.contains(range.commonAncestorContainer)
            && range.commonAncestorContainer !== editor) {
            return false;
        }
        if (!range.collapsed) {
            return deleteSelectedAtomicImages(range, editor);
        }
        return deleteAdjacentAtomicImage(range, direction, editor);
    }

    function attachAtomicDeletion(editor, onChange) {
        if (!editor || editor.dataset.atomicImageDeletion === 'true') {
            return function () {
            };
        }
        editor.dataset.atomicImageDeletion = 'true';
        var composing = false;
        var lastKeyDeletion = null;
        var keyDeletionTimer = null;

        function onCompositionStart() {
            composing = true;
        }

        function onCompositionEnd() {
            composing = false;
        }

        function applyDeletion(event, direction, source) {
            if (composing
                || event.isComposing
                || event.keyCode === 229) {
                return false;
            }

            if (source === 'beforeinput'
                && lastKeyDeletion
                && lastKeyDeletion.direction === direction
                && Date.now() - lastKeyDeletion.time < 160) {
                event.preventDefault();
                lastKeyDeletion = null;
                window.clearTimeout(keyDeletionTimer);
                return true;
            }

            if (!handleAtomicDeletion(editor, direction)) {
                return false;
            }

            event.preventDefault();
            if (source === 'keydown') {
                lastKeyDeletion = {
                    direction: direction,
                    time: Date.now()
                };
                window.clearTimeout(keyDeletionTimer);
                keyDeletionTimer = window.setTimeout(function () {
                    lastKeyDeletion = null;
                }, 180);
            }
            onChange();
            return true;
        }

        function onBeforeInput(event) {
            if (composing || event.isComposing) {
                return;
            }
            var direction = null;
            if (/^delete.*Backward$/i.test(event.inputType || '')) {
                direction = 'backward';
            } else if (/^delete.*Forward$/i.test(event.inputType || '')) {
                direction = 'forward';
            }
            if (direction) {
                applyDeletion(event, direction, 'beforeinput');
            }
        }

        function onKeyDown(event) {
            if (composing
                || event.isComposing
                || event.keyCode === 229) {
                return;
            }
            var direction = event.key === 'Backspace'
                ? 'backward'
                : event.key === 'Delete'
                    ? 'forward'
                    : null;
            if (direction) {
                applyDeletion(event, direction, 'keydown');
            }
        }

        editor.addEventListener('compositionstart', onCompositionStart);
        editor.addEventListener('compositionend', onCompositionEnd);
        editor.addEventListener('beforeinput', onBeforeInput);
        editor.addEventListener('keydown', onKeyDown);

        return function () {
            window.clearTimeout(keyDeletionTimer);
            editor.removeEventListener(
                'compositionstart',
                onCompositionStart);
            editor.removeEventListener(
                'compositionend',
                onCompositionEnd);
            editor.removeEventListener('beforeinput', onBeforeInput);
            editor.removeEventListener('keydown', onKeyDown);
            delete editor.dataset.atomicImageDeletion;
        };
    }

    function createStickerImage(item) {
        var url = normalizeStickerUrl(item && item.url);
        if (!url) {
            return null;
        }
        var stickerToken = buildStickerToken(url);
        var image = document.createElement('img');
        image.src = url;
        image.alt = item.title || '表情包';
        image.className = 'comment-sticker-inline';
        image.dataset.commentImage = 'sticker';
        image.dataset.sourceUrl = url;
        if (stickerToken) {
            image.dataset.stickerToken = stickerToken;
        }
        image.setAttribute('contenteditable', 'false');
        image.setAttribute('draggable', 'false');
        return image;
    }

    function selectionBelongsToEditor(range, editor) {
        return range
            && (editor.contains(range.commonAncestorContainer)
                || range.commonAncestorContainer === editor);
    }

    function saveSelection(state) {
        var selection = window.getSelection();
        if (selection && selection.rangeCount) {
            var range = selection.getRangeAt(0);
            if (selectionBelongsToEditor(range, state.editor)) {
                state.savedRange = range.cloneRange();
            }
        }
    }

    function insertSticker(state, item) {
        var image = createStickerImage(item);
        if (!image) {
            return false;
        }
        var selection = window.getSelection();
        if (!selection) {
            return false;
        }
        var range = state.savedRange;
        if (!selectionBelongsToEditor(range, state.editor)) {
            range = document.createRange();
            range.selectNodeContents(state.editor);
            range.collapse(false);
        }
        try {
            range.deleteContents();
            var caretPadding = document.createTextNode('\u200B');
            var fragment = document.createDocumentFragment();
            fragment.appendChild(image);
            fragment.appendChild(caretPadding);
            range.insertNode(fragment);
            range.setStartAfter(caretPadding);
            range.collapse(true);
            selection.removeAllRanges();
            selection.addRange(range);
            state.savedRange = range.cloneRange();
            focusWithoutPageScroll(
                state.editor,
                state.openPagePosition || capturePagePosition());
            state.onChange();
            return true;
        } catch (error) {
            return false;
        }
    }

    // ---------- 最近用过 ----------
    function readRecent() {
        try {
            var raw = window.localStorage.getItem(RECENT_KEY);
            var list = raw ? JSON.parse(raw) : [];
            if (!Array.isArray(list)) {
                return [];
            }
            return list.filter(function (item) {
                return item && normalizeStickerUrl(item.url);
            }).slice(0, RECENT_LIMIT);
        } catch (ignored) {
            return [];
        }
    }

    function rememberRecent(item) {
        try {
            var list = readRecent().filter(function (existing) {
                return normalizeStickerUrl(existing.url) !== item.url;
            });
            list.unshift({url: item.url, title: item.title || ''});
            window.localStorage.setItem(
                RECENT_KEY,
                JSON.stringify(list.slice(0, RECENT_LIMIT)));
        } catch (ignored) {
            // 隐私模式或存储被禁用时只是没有「最近用过」
        }
    }

    // ---------- 图片张数 ----------
    function imageCount(state) {
        var stickers = state.editor.querySelectorAll(
            'img[data-comment-image="sticker"]').length;
        var photos = state.photoState && state.photoState.items
            ? state.photoState.items.length
            : 0;
        return stickers + photos;
    }

    function updateLimit(state) {
        var count = imageCount(state);
        var full = count >= MAX_IMAGES;
        state.panel.classList.toggle('is-full', full);
        state.countLabel.textContent = count > 0
            ? '已用 ' + Math.min(count, MAX_IMAGES) + '/' + MAX_IMAGES + ' 张'
            : '';
        state.footer.hidden = count === 0;
        state.hint.textContent = full
            ? '最多 ' + MAX_IMAGES + ' 张图（含表情包），删掉一张再选'
            : '';
        return full;
    }

    // ---------- 打开状态 ----------
    function updateBodyOpenState() {
        var hasOpenPicker = pickerStates.some(function (state) {
            return !state.destroyed && state.open;
        });
        document.body.classList.toggle(
            'comment-sticker-open',
            hasOpenPicker);
    }

    function placePanel(state) {
        if (!state.open) {
            return;
        }
        var panel = state.panel;
        var viewportHeight = window.innerHeight
            || document.documentElement.clientHeight;
        if (state.mobile) {
            var viewport = window.visualViewport;
            var visibleHeight = viewport ? viewport.height : viewportHeight;
            // 软键盘把可视区顶上去时，抽屉底边跟着抬到键盘上沿
            var keyboardInset = viewport
                ? Math.max(0, viewportHeight - viewport.height - viewport.offsetTop)
                : 0;
            var sheetHeight = Math.min(
                Math.round(viewportHeight * 0.62),
                520,
                Math.floor(visibleHeight - 12));
            panel.style.left = '0px';
            panel.style.top = 'auto';
            panel.style.bottom = Math.round(keyboardInset) + 'px';
            panel.style.width = '';
            panel.style.height = Math.max(240, sheetHeight) + 'px';
            return;
        }

        var viewportWidth = document.documentElement.clientWidth
            || window.innerWidth;
        var triggerRect = state.trigger.getBoundingClientRect();
        if (triggerRect.bottom < 0 || triggerRect.top > viewportHeight) {
            // 按钮已经滚出视口，浮层继续悬着就和内容脱节了
            closePicker(state, false);
            return;
        }
        var gutter = 12;
        var gap = 8;
        var width = Math.min(PANEL_WIDTH, viewportWidth - gutter * 2);
        var availableBelow = viewportHeight - triggerRect.bottom - gap - gutter;
        var availableAbove = triggerRect.top - gap - gutter;
        // 优先向下：往上开会盖住输入框，连着选时看不到插进去的效果。
        // 下方实在太挤（不到 300px）且上方更宽裕时才翻上去。
        var upward = availableBelow < MIN_COMFORT_HEIGHT
            && availableAbove > availableBelow;
        var height = Math.max(
            Math.min(260, viewportHeight - gutter * 2),
            Math.min(PANEL_HEIGHT, upward ? availableAbove : availableBelow));
        var left = Math.min(
            Math.max(gutter, triggerRect.left - 8),
            viewportWidth - width - gutter);
        var top = upward
            ? triggerRect.top - gap - height
            : triggerRect.bottom + gap;
        top = Math.max(gutter, Math.min(top, viewportHeight - height - gutter));
        panel.classList.toggle('comment-sticker-panel-upward', upward);
        panel.style.left = Math.round(left) + 'px';
        panel.style.top = Math.round(top) + 'px';
        panel.style.bottom = 'auto';
        panel.style.width = Math.round(width) + 'px';
        panel.style.height = Math.round(height) + 'px';
    }

    function schedulePlacement(state) {
        if (state.placementFrame) {
            return;
        }
        state.placementFrame = window.requestAnimationFrame(function () {
            state.placementFrame = 0;
            if (!state.destroyed) {
                placePanel(state);
            }
        });
    }

    function applyViewportMode(state) {
        state.mobile = isMobilePickerViewport();
        state.panel.classList.toggle('comment-sticker-panel-mobile', state.mobile);
        state.panel.setAttribute('aria-modal', state.mobile ? 'true' : 'false');
        state.backdrop.hidden = !state.mobile;
        var stability = pageScrollStability();
        if (state.mobile && !state.pageLockToken
            && stability && typeof stability.acquire === 'function') {
            state.pageLockToken = stability.acquire('comment-sticker-picker');
        } else if (!state.mobile && state.pageLockToken
            && stability && typeof stability.release === 'function') {
            stability.release(state.pageLockToken);
            state.pageLockToken = null;
        }
        updateLimit(state);
    }

    function openPicker(state) {
        if (!state || state.destroyed || state.open) {
            return;
        }
        pruneDisconnectedStates();
        pickerStates.forEach(function (otherState) {
            if (otherState !== state && otherState.open) {
                closePicker(otherState, false);
            }
        });
        state.openPagePosition = capturePagePosition();
        // 只在打开时挂到 body、关闭时摘下。打开期间绝不再移动节点：手机软键盘
        // 改变视口时重新 append 会让聚焦中的搜索框失焦，键盘当场收回。
        if (state.backdrop.parentNode !== document.body) {
            document.body.appendChild(state.backdrop);
        }
        if (state.panel.parentNode !== document.body) {
            document.body.appendChild(state.panel);
        }
        state.open = true;
        state.panel.hidden = false;
        state.trigger.setAttribute('aria-expanded', 'true');
        applyViewportMode(state);
        placePanel(state);
        updateBodyOpenState();
        if (!state.loaded) {
            state.loaded = true;
            selectMode(state, 'latest', '');
        }
        if (!state.mobile) {
            window.setTimeout(function () {
                if (state.open && !state.destroyed) {
                    focusWithoutPageScroll(
                        state.searchInput,
                        state.openPagePosition);
                }
            }, 0);
        }
    }

    function closePicker(state, restoreFocus) {
        if (!state || !state.open) {
            return;
        }
        var stablePosition = state.openPagePosition || capturePagePosition();
        state.open = false;
        if (state.searchInput) {
            state.searchInput.blur();
        }
        state.panel.hidden = true;
        state.backdrop.hidden = true;
        state.trigger.setAttribute('aria-expanded', 'false');
        [state.panel, state.backdrop].forEach(function (element) {
            if (element.parentNode) {
                element.parentNode.removeChild(element);
            }
        });
        if (state.placementFrame) {
            window.cancelAnimationFrame(state.placementFrame);
            state.placementFrame = 0;
        }
        updateBodyOpenState();
        if (state.pageLockToken) {
            var stability = pageScrollStability();
            if (stability && typeof stability.release === 'function') {
                stablePosition = stability.release(state.pageLockToken)
                    || stablePosition;
            }
            state.pageLockToken = null;
        }
        if (restoreFocus && state.trigger.isConnected) {
            focusWithoutPageScroll(state.trigger, stablePosition);
        }
        state.openPagePosition = null;
    }

    // ---------- 列表 ----------
    function setStatus(state, message, onRetry) {
        state.status.innerHTML = '';
        state.status.hidden = !message;
        if (!message) {
            return;
        }
        var text = document.createElement('span');
        text.textContent = message;
        state.status.appendChild(text);
        if (onRetry) {
            var retry = document.createElement('button');
            retry.type = 'button';
            retry.className = 'comment-sticker-retry';
            retry.textContent = '重试';
            retry.addEventListener('click', onRetry);
            state.status.appendChild(retry);
        }
    }

    function showImageFailure(state) {
        setStatus(state, '表情包图片加载失败，请重试', function () {
            selectMode(state, state.mode, state.keyword, state.typedSearch, true);
        });
    }

    function renderSkeleton(state) {
        for (var index = 0; index < 12; index += 1) {
            var skeleton = document.createElement('span');
            skeleton.className = 'comment-sticker-skeleton';
            state.grid.appendChild(skeleton);
        }
    }

    function clearSkeleton(state) {
        Array.prototype.slice.call(
            state.grid.querySelectorAll('.comment-sticker-skeleton'))
            .forEach(function (node) {
                node.parentNode.removeChild(node);
            });
    }

    function renderItems(state, items) {
        items.forEach(function (item) {
            var url = normalizeStickerUrl(item && item.url);
            if (!url || state.seen[url]) {
                return;
            }
            state.seen[url] = true;
            var title = (item.title || '').trim();
            var button = document.createElement('button');
            button.type = 'button';
            button.className = 'comment-sticker-item is-loading';
            button.dataset.url = url;
            button.dataset.title = title || '表情包';
            button.title = title || '插入表情包';
            var image = document.createElement('img');
            image.alt = title || '表情包';
            image.loading = 'lazy';
            image.decoding = 'async';
            image.referrerPolicy = 'no-referrer-when-downgrade';
            image.addEventListener('load', function () {
                button.classList.remove('is-loading');
            });
            image.addEventListener('error', function () {
                if (button.parentNode === state.grid) {
                    button.remove();
                    if (!state.grid.childElementCount && !state.isLoading) showImageFailure(state);
                }
            });
            image.src = url;
            button.appendChild(image);
            state.grid.appendChild(button);
        });
    }

    function updateMoreButton(state) {
        state.moreButton.hidden = !state.hasNext;
        state.moreButton.disabled = state.isLoading;
        state.moreButton.textContent = state.isLoading ? '加载中…' : '加载更多';
    }

    function nearListEnd(state) {
        var body = state.body;
        return body.scrollTop + body.clientHeight >= body.scrollHeight - 160;
    }

    function loadNext(state, refresh) {
        if (!state || state.destroyed || state.isLoading) {
            return;
        }
        var token = state.requestToken;
        var keyword = state.mode === 'search' ? state.keyword : '';
        var firstPage = state.pageNumber === 1;
        state.isLoading = true;
        setStatus(state, '');
        if (firstPage) {
            renderSkeleton(state);
        }
        updateMoreButton(state);
        fetchPage(keyword, state.pageNumber, refresh)
            .then(function (result) {
                if (state.destroyed || token !== state.requestToken) {
                    return;
                }
                result = result || {};
                var items = Array.isArray(result.items) ? result.items : [];
                state.isLoading = false;
                clearSkeleton(state);
                renderItems(state, items);
                state.pageNumber += 1;
                state.hasNext = Boolean(result.hasNext) && items.length > 0;
                if (!state.grid.childElementCount && Object.keys(state.seen).length) {
                    showImageFailure(state);
                } else if (!state.grid.childElementCount) {
                    setStatus(state, keyword
                        ? '没有找到“' + keyword + '”相关的表情包，换个词试试'
                        : '暂时没有可用的表情包');
                } else if (result.stale) {
                    setStatus(state, '网络不太好，先展示缓存的结果');
                }
                updateMoreButton(state);
                // 第一页不够撑满列表时滚动事件不会触发，主动补一页
                window.requestAnimationFrame(function () {
                    if (state.open && state.hasNext && state.grid.childElementCount && nearListEnd(state)) {
                        loadNext(state);
                    }
                });
            })
            .catch(function (error) {
                if (state.destroyed || token !== state.requestToken) {
                    return;
                }
                state.isLoading = false;
                clearSkeleton(state);
                setStatus(state, (error && error.message) || '表情包加载失败', function () {
                    loadNext(state, true);
                });
                updateMoreButton(state);
            });
    }

    function renderChips(state) {
        var chips = [];
        if (readRecent().length) {
            chips.push({mode: 'recent', keyword: '', label: '最近用过'});
        }
        chips.push({mode: 'latest', keyword: '', label: '最新'});
        QUICK_KEYWORDS.forEach(function (keyword) {
            chips.push({mode: 'search', keyword: keyword, label: keyword});
        });
        state.chips.innerHTML = '';
        chips.forEach(function (chip) {
            var button = document.createElement('button');
            button.type = 'button';
            button.className = 'comment-sticker-chip';
            button.dataset.mode = chip.mode;
            button.dataset.keyword = chip.keyword;
            button.textContent = chip.label;
            var active = state.mode === chip.mode
                && (chip.mode !== 'search' || state.keyword === chip.keyword)
                && !state.typedSearch;
            button.classList.toggle('is-active', active);
            button.setAttribute('aria-pressed', active ? 'true' : 'false');
            state.chips.appendChild(button);
        });
    }

    function selectMode(state, mode, keyword, typed, refresh) {
        state.mode = mode;
        state.keyword = keyword || '';
        state.typedSearch = Boolean(typed);
        state.requestToken += 1;
        state.isLoading = false;
        state.pageNumber = 1;
        state.hasNext = false;
        state.seen = Object.create(null);
        state.grid.innerHTML = '';
        state.body.scrollTop = 0;
        if (!typed) {
            state.searchInput.value = '';
            updateClearButtonState(state);
        }
        renderChips(state);
        if (mode === 'recent') {
            renderItems(state, readRecent());
            setStatus(state, state.grid.children.length ? '' : '还没有用过表情包');
            updateMoreButton(state);
            return;
        }
        loadNext(state, refresh);
    }

    function updateClearButtonState(state) {
        state.clearSearchButton.hidden =
            state.searchInput.value.trim().length === 0;
    }

    function applySearch(state) {
        var keyword = state.searchInput.value.trim();
        updateClearButtonState(state);
        if (keyword) {
            selectMode(state, 'search', keyword, true);
        } else {
            selectMode(state, 'latest', '');
        }
    }

    function pickSticker(state, itemButton) {
        if (updateLimit(state)) {
            state.panel.classList.remove('is-shaking');
            void state.panel.offsetWidth;
            state.panel.classList.add('is-shaking');
            return;
        }
        var item = {
            url: itemButton.dataset.url,
            title: itemButton.dataset.title
        };
        if (!insertSticker(state, item)) {
            return;
        }
        rememberRecent(item);
        if (window.navigator && window.navigator.vibrate) {
            window.navigator.vibrate(8);
        }
        if (state.mobile) {
            closePicker(state, false);
            return;
        }
        itemButton.classList.add('is-picked');
        window.setTimeout(function () {
            itemButton.classList.remove('is-picked');
        }, 420);
        updateLimit(state);
    }

    // ---------- 构建 ----------
    function buildPicker(state) {
        var host = document.createElement('span');
        host.className = 'comment-sticker-host';

        var trigger = document.createElement('button');
        trigger.type = 'button';
        trigger.setAttribute('aria-expanded', 'false');
        trigger.setAttribute('aria-haspopup', 'dialog');
        trigger.className = 'comment-sticker-trigger';
        trigger.setAttribute('aria-label', '打开表情包');
        trigger.setAttribute('title', '表情包');
        // 和左边的表情（笑脸）、右边的图片（相片）一样只放图标：眯眼大笑脸表示斗图
        trigger.innerHTML =
            '<i class="far fa-face-laugh-squint" aria-hidden="true"></i>';

        var backdrop = document.createElement('div');
        backdrop.className = 'comment-sticker-backdrop';
        backdrop.hidden = true;

        var panel = document.createElement('section');
        panel.className = 'comment-sticker-panel';
        panel.hidden = true;
        panel.setAttribute('role', 'dialog');
        panel.setAttribute('aria-label', '选择表情包');
        panel.innerHTML =
            '<div class="comment-sticker-head">'
            + '<label class="comment-sticker-search-field">'
            + '<i class="fas fa-search" aria-hidden="true"></i>'
            + '<input type="search" maxlength="30" enterkeyhint="search" '
            + 'placeholder="搜索表情包" aria-label="搜索表情包">'
            + '<button type="button" class="comment-sticker-search-clear" '
            + 'aria-label="清空搜索" hidden>&times;</button>'
            + '</label>'
            + '<button type="button" class="comment-sticker-close" '
            + 'aria-label="关闭表情包"><i class="fas fa-times" aria-hidden="true"></i></button>'
            + '</div>'
            + '<div class="comment-sticker-chips" aria-label="表情包分类"></div>'
            + '<div class="comment-sticker-body">'
            + '<div class="comment-sticker-grid"></div>'
            + '<div class="comment-sticker-status" aria-live="polite" hidden></div>'
            + '<button type="button" class="comment-sticker-more" hidden>加载更多</button>'
            + '</div>'
            + '<div class="comment-sticker-foot" hidden>'
            + '<span class="comment-sticker-hint"></span>'
            + '<span class="comment-sticker-count"></span>'
            + '</div>';

        state.anchor.parentNode.insertBefore(host, state.anchor.nextSibling);
        host.appendChild(trigger);

        state.host = host;
        state.trigger = trigger;
        state.backdrop = backdrop;
        state.panel = panel;
        state.body = panel.querySelector('.comment-sticker-body');
        state.grid = panel.querySelector('.comment-sticker-grid');
        state.status = panel.querySelector('.comment-sticker-status');
        state.chips = panel.querySelector('.comment-sticker-chips');
        state.moreButton = panel.querySelector('.comment-sticker-more');
        state.footer = panel.querySelector('.comment-sticker-foot');
        state.hint = panel.querySelector('.comment-sticker-hint');
        state.countLabel = panel.querySelector('.comment-sticker-count');
        state.searchInput = panel.querySelector('input[type="search"]');
        state.clearSearchButton = panel.querySelector(
            '.comment-sticker-search-clear');
        state.replyPicker = Boolean(state.anchor.closest('.reply-modal'));
        panel.classList.toggle('comment-sticker-panel-reply', state.replyPicker);

        trigger.addEventListener('pointerdown', function () {
            saveSelection(state);
        });
        trigger.addEventListener('click', function (event) {
            event.preventDefault();
            event.stopPropagation();
            if (state.open) {
                closePicker(state, true);
            } else {
                openPicker(state);
            }
        });
        backdrop.addEventListener('click', function () {
            closePicker(state, false);
        });
        panel.querySelector('.comment-sticker-close')
            .addEventListener('click', function () {
                closePicker(state, true);
            });
        panel.addEventListener('click', function (event) {
            event.stopPropagation();
            var target = event.target && event.target.nodeType === 1
                ? event.target
                : event.target && event.target.parentElement;
            if (!target || !target.closest) {
                return;
            }
            var chip = target.closest('.comment-sticker-chip');
            if (chip) {
                selectMode(state, chip.dataset.mode, chip.dataset.keyword);
                return;
            }
            var itemButton = target.closest('.comment-sticker-item');
            if (itemButton) {
                pickSticker(state, itemButton);
            }
        });
        state.body.addEventListener('scroll', function () {
            if (state.hasNext && nearListEnd(state)) {
                loadNext(state);
            }
        }, {passive: true});
        state.moreButton.addEventListener('click', function () {
            loadNext(state);
        });
        state.searchInput.addEventListener('input', function () {
            updateClearButtonState(state);
            window.clearTimeout(state.searchTimer);
            state.searchTimer = window.setTimeout(function () {
                applySearch(state);
            }, 350);
        });
        state.searchInput.addEventListener('keydown', function (event) {
            if (event.key === 'Enter') {
                event.preventDefault();
                window.clearTimeout(state.searchTimer);
                applySearch(state);
                if (state.mobile) {
                    // 回车后收起键盘，把位置让给结果
                    state.searchInput.blur();
                }
            }
        });
        state.clearSearchButton.addEventListener('click', function () {
            state.searchInput.value = '';
            window.clearTimeout(state.searchTimer);
            applySearch(state);
            focusWithoutPageScroll(state.searchInput, capturePagePosition());
        });
        panel.addEventListener('animationend', function () {
            panel.classList.remove('is-shaking');
        });
    }

    // ---------- 生命周期 ----------
    function disposeState(state, removeElements) {
        if (!state || state.destroyed) {
            return;
        }
        // 先关（会释放滚动锁、把页面停回原位），再标记销毁
        closePicker(state, false);
        state.destroyed = true;
        state.requestToken += 1;
        window.clearTimeout(state.searchTimer);
        if (state.atomicDeletionCleanup) {
            state.atomicDeletionCleanup();
        }
        if (state.editor
            && state.editor.dataset.stickerPicker === 'true') {
            delete state.editor.dataset.stickerPicker;
        }
        if (state.photoState && window.CommentPhotoUpload) {
            window.CommentPhotoUpload.destroy(state.photoState);
            state.photoState = null;
        }
        if (removeElements && state.host && state.host.parentNode) {
            state.host.parentNode.removeChild(state.host);
        }
    }

    function pruneDisconnectedStates() {
        pickerStates = pickerStates.filter(function (state) {
            if (state.destroyed) {
                return false;
            }
            if (!state.editor.isConnected
                || !state.trigger
                || !state.trigger.isConnected) {
                disposeState(state, false);
                return false;
            }
            return true;
        });
        updateBodyOpenState();
    }

    function forEachOpenState(callback) {
        pickerStates.forEach(function (state) {
            if (!state.destroyed && state.open) {
                callback(state);
            }
        });
    }

    function ensureGlobalPickerEvents() {
        if (globalPickerEventsAttached) {
            return;
        }
        globalPickerEventsAttached = true;
        document.addEventListener('click', function (event) {
            pruneDisconnectedStates();
            forEachOpenState(function (state) {
                if (!state.mobile
                    && !state.panel.contains(event.target)
                    && !state.trigger.contains(event.target)) {
                    closePicker(state, false);
                }
            });
        });
        document.addEventListener('keydown', function (event) {
            if (event.key !== 'Escape') {
                return;
            }
            var closed = false;
            forEachOpenState(function (state) {
                closePicker(state, true);
                closed = true;
            });
            if (closed) {
                event.preventDefault();
                event.stopPropagation();
            }
        }, true);
        window.addEventListener('resize', function () {
            pruneDisconnectedStates();
            forEachOpenState(function (state) {
                applyViewportMode(state);
                schedulePlacement(state);
            });
        });
        document.addEventListener('scroll', function (event) {
            var target = event.target;
            if (target && target.nodeType === 1 && target.closest
                && target.closest('.comment-sticker-panel')) {
                return;
            }
            forEachOpenState(function (state) {
                if (!state.mobile) {
                    schedulePlacement(state);
                }
            });
        }, true);
        if (window.visualViewport) {
            var onViewport = function () {
                forEachOpenState(function (state) {
                    if (state.mobile) {
                        schedulePlacement(state);
                    }
                });
            };
            window.visualViewport.addEventListener('resize', onViewport);
            window.visualViewport.addEventListener('scroll', onViewport);
        }
        if (window.MutationObserver && document.body) {
            pickerObserver = new window.MutationObserver(function () {
                pruneDisconnectedStates();
            });
            pickerObserver.observe(document.body, {
                childList: true,
                subtree: true
            });
        }
    }

    function requestKey(keyword, page) {
        return keyword + ':' + page;
    }

    function fetchPage(keyword, page, refresh) {
        var key = requestKey(keyword, page);
        if (!refresh && requestCache[key]) {
            return requestCache[key];
        }
        var query = '?page=' + encodeURIComponent(page);
        if (keyword) {
            query += '&keyword=' + encodeURIComponent(keyword);
        }
        var request = window.fetch(API_URL + query, {
            credentials: 'same-origin',
            headers: {
                'Accept': 'application/json'
            }
        }).then(function (response) {
            return response.json().catch(function () {
                return {};
            }).then(function (payload) {
                if (!response.ok) {
                    throw new Error(payload.message || '表情包加载失败');
                }
                return payload;
            });
        }).catch(function (error) {
            delete requestCache[key];
            throw error;
        });
        requestCache[key] = request;
        return request;
    }

    function attach(options) {
        options = options || {};
        var editor = options.editor;
        var anchor = options.anchor;
        if (!editor || !anchor || editor.dataset.stickerPicker === 'true') {
            return null;
        }
        editor.dataset.stickerPicker = 'true';
        if (anchor.tagName === 'BUTTON' && !anchor.getAttribute('type')) {
            anchor.setAttribute('type', 'button');
        }
        var state = {
            editor: editor,
            textarea: options.textarea || null,
            anchor: anchor,
            onChange: typeof options.onChange === 'function'
                ? options.onChange
                : function () {
                    if (state.textarea) {
                        state.textarea.value = serializeEditor(editor);
                    }
                },
            mode: 'latest',
            keyword: '',
            typedSearch: false,
            pageNumber: 1,
            hasNext: false,
            loaded: false,
            open: false,
            mobile: false,
            seen: Object.create(null),
            requestToken: 0,
            savedRange: null,
            searchTimer: null,
            isLoading: false,
            placementFrame: 0,
            atomicDeletionCleanup: null,
            pageLockToken: null,
            openPagePosition: null,
            destroyed: false
        };

        ['keyup', 'mouseup', 'focus', 'input'].forEach(function (eventName) {
            editor.addEventListener(eventName, function () {
                saveSelection(state);
            });
        });
        // 输入框里删掉表情包或照片后，面板开着的话立刻解除「已满」
        editor.addEventListener('input', function () {
            if (state.open) {
                updateLimit(state);
            }
        });
        state.atomicDeletionCleanup = attachAtomicDeletion(
            editor,
            function () {
                state.onChange();
                saveSelection(state);
                if (state.open) {
                    updateLimit(state);
                }
            });
        buildPicker(state);
        // 同一个输入框顺带挂上「图片」上传按钮，按钮放在表情包按钮右边
        if (window.CommentPhotoUpload
            && typeof window.CommentPhotoUpload.attach === 'function') {
            state.photoState = window.CommentPhotoUpload.attach({
                editor: editor,
                after: state.trigger,
                onChange: function () {
                    state.onChange();
                    if (state.open) {
                        updateLimit(state);
                    }
                }
            });
        }
        pickerStates.push(state);
        ensureGlobalPickerEvents();
        return state;
    }

    function destroy(state) {
        disposeState(state, true);
        pickerStates = pickerStates.filter(function (item) {
            return item !== state && !item.destroyed;
        });
        updateBodyOpenState();
    }

    // ---------- 已发出留言里的失效表情包 ----------
    // 表情包是 dogetu 的外链，对方删图后旧留言里就是一张裂图（2026-09 实测 about 页 #2423 已 404）。
    // 换成一行小字；只管留言正文与弹幕墙，选择面板和输入框里的不动。
    function replaceMissingSticker(image) {
        if (!image || image.tagName !== 'IMG' || !image.parentNode
            || !image.closest('.comment, .message-danmaku-item')) {
            return;
        }
        var url = normalizeStickerUrl(image.getAttribute('src'));
        if (!url) return;
        if (image.src !== url) {
            image.src = url;
            return;
        }
        var note = document.createElement('span');
        note.className = 'comment-sticker-missing';
        note.textContent = '[表情包已失效]';
        image.parentNode.replaceChild(note, image);
    }

    document.addEventListener('error', function (event) {
        replaceMissingSticker(event.target);
    }, true);

    window.addEventListener('load', function () {
        // 脚本加载前就已经失败的图不会再触发 error，补扫一遍
        Array.prototype.slice.call(document.querySelectorAll('.comment img, .message-danmaku-item img'))
            .forEach(function (image) {
                if (image.complete && image.naturalWidth === 0) {
                    replaceMissingSticker(image);
                }
            });
    });

    window.CommentStickerPicker = {
        attach: attach,
        destroy: destroy,
        serializeEditor: serializeEditor,
        normalizeStickerUrl: normalizeStickerUrl,
        stickerUrlFromToken: stickerUrlFromToken,
        stickerMarkup: stickerMarkup,
        buildStickerToken: buildStickerToken,
        handleAtomicDeletion: handleAtomicDeletion
    };
}(window, document));
