/**
 * 后台新建/编辑文章页的「发布预览」（仅 PC，≥1200px）。
 *
 * 正文用发布时同一个 simplemde.markdown() 生成（save() 里存进 articleContent 的就是它），
 * 写进一个加载了前台文章页全部样式的 iframe，所以看到的就是发布后的样子。
 * 移动端这一栏整个隐藏，iframe 也不加载。
 */
(function (window, document) {
    'use strict';

    var DESKTOP = window.matchMedia('(min-width: 1200px)');
    var EMPTY_HTML = '<p class="article-preview-empty">在左侧编辑器输入正文，这里会实时显示发布后的样子。</p>';

    function attach(getEditor, titleInput) {
        var frame = document.getElementById('articlePreviewFrame');
        if (!frame) {
            return;
        }
        var ready = false;
        var timer = null;
        var expectedEditorTop = null;
        var expectedPreviewTop = null;
        var expectedEditorProgress = null;
        var correctionSteps = 0;
        var previewWindow = null;

        function editor() {
            var instance = getEditor();
            return instance && instance.codemirror ? instance : null;
        }

        function frameDocument() {
            try {
                return frame.contentDocument;
            } catch (ignored) {
                return null;
            }
        }

        function render() {
            timer = null;
            var instance = editor();
            var doc = frameDocument();
            if (!ready || !instance || !doc || !DESKTOP.matches) {
                return;
            }
            var content = doc.getElementById('article-content');
            var title = doc.getElementById('previewTitle');
            if (!content || !title) {
                return;
            }
            var markdown = instance.value();
            content.innerHTML = markdown.trim() ? instance.markdown(markdown) : EMPTY_HTML;
            // 公式交给预览页里的 article-math.js 用 KaTeX 渲染
            if (frame.contentWindow && typeof frame.contentWindow.renderArticleMath === 'function') {
                frame.contentWindow.renderArticleMath(content);
            }
            var text = titleInput ? titleInput.value.trim() : '';
            title.textContent = text || '未命名文章';
            syncScroll();
        }

        function schedule() {
            if (timer !== null) {
                window.clearTimeout(timer);
            }
            timer = window.setTimeout(render, 250);
        }

        function position() {
            var instance = editor();
            var doc = frameDocument();
            if (!ready || !DESKTOP.matches || !instance || !doc || !frame.contentWindow) return null;
            var root = doc.scrollingElement || doc.documentElement;
            // Public themes can make body its own scrollport inside the iframe.
            var body = doc.body;
            if (body && body !== root && body.clientHeight > 0
                && body.scrollHeight > body.clientHeight + 1
                && /^(auto|scroll)$/.test(frame.contentWindow.getComputedStyle(body).overflowY)) {
                root = body;
            }
            return {cm: instance.codemirror, info: instance.codemirror.getScrollInfo(), root: root,
                previewRange: Math.max(0, root.scrollHeight - root.clientHeight)};
        }

        function progress(top, range) {
            return range > 0 ? Math.max(0, Math.min(1, top / range)) : 0;
        }

        // Ignore only the scroll event caused by our own update. A user can take
        // over either pane immediately, without a timeout or a reciprocal jump.
        function syncScroll() {
            var state = position();
            if (!state) return;
            if (expectedEditorTop !== null && Math.abs(state.info.top - expectedEditorTop) <= 1) {
                // CodeMirror measures wrapped lines as they enter the viewport.
                // Recompute the target if that measurement changes the total height.
                var corrected = expectedEditorProgress * Math.max(0, state.info.height - state.info.clientHeight);
                if (expectedEditorProgress !== null && Math.abs(state.info.top - corrected) > 1 && correctionSteps++ < 8) {
                    expectedEditorTop = corrected;
                    state.cm.scrollTo(state.info.left, corrected);
                    return;
                }
                expectedEditorTop = expectedEditorProgress = null;
                return;
            }
            expectedEditorTop = expectedEditorProgress = null;
            var range = Math.max(0, state.info.height - state.info.clientHeight);
            var target = progress(state.info.top, range) * state.previewRange;
            if (Math.abs(state.root.scrollTop - target) <= 1) return;
            expectedPreviewTop = target;
            state.root.scrollTo(0, target);
        }

        function syncEditorFromPreview() {
            var state = position();
            if (!state) return;
            if (expectedPreviewTop !== null && Math.abs(state.root.scrollTop - expectedPreviewTop) <= 1) {
                expectedPreviewTop = null;
                return;
            }
            expectedPreviewTop = null;
            if (!state.previewRange) return;
            var range = Math.max(0, state.info.height - state.info.clientHeight);
            var ratio = progress(state.root.scrollTop, state.previewRange);
            var target = ratio * range;
            if (Math.abs(state.info.top - target) <= 1) return;
            expectedEditorProgress = ratio;
            correctionSteps = 0;
            expectedEditorTop = target;
            state.cm.scrollTo(state.info.left, target);
        }

        function load() {
            if (!DESKTOP.matches || frame.getAttribute('src')) {
                return;
            }
            frame.setAttribute('src', frame.getAttribute('data-src'));
        }

        frame.addEventListener('load', function () {
            ready = true;
            expectedEditorTop = expectedPreviewTop = expectedEditorProgress = null;
            if (previewWindow) previewWindow.removeEventListener('scroll', syncEditorFromPreview, true);
            previewWindow = frame.contentWindow;
            if (previewWindow) previewWindow.addEventListener('scroll', syncEditorFromPreview, {passive: true, capture: true});
            var doc = frameDocument();
            if (doc && !doc.querySelector('base')) {
                // 预览里点链接别把 iframe 自己带走
                var base = doc.createElement('base');
                base.target = '_blank';
                doc.head.appendChild(base);
            }
            render();
        });

        var instance = editor();
        if (instance) {
            instance.codemirror.on('change', schedule);
            instance.codemirror.on('scroll', syncScroll);
        }
        if (titleInput) {
            titleInput.addEventListener('input', schedule);
        }
        var onMediaChange = function () {
            load();
            schedule();
        };
        if (DESKTOP.addEventListener) {
            DESKTOP.addEventListener('change', onMediaChange);
        } else if (DESKTOP.addListener) {
            DESKTOP.addListener(onMediaChange);
        }
        load();
    }

    window.AdminArticlePreview = {attach: attach};
})(window, document);
