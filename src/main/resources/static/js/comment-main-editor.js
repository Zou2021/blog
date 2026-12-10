/* 文章页、留言板主输入框的表情面板与编辑框同步（原 pinghsu-post-9.js 与 pinghsu-links-9.js，2026-10-08 合并）。
   表情清单来自 comment-emoji-catalog.js；表情包面板（comment-sticker-picker.js）也挂在这个输入框上。 */
(function () {
    var editorScript = document.currentScript;

    function parseAutoHeight(value) {
        var parts = String(value || '').split(',').map(Number);
        return parts.length === 2 && parts[0] > 0 && parts[1] >= parts[0] ? {min: parts[0], max: parts[1]} : null;
    }

    document.addEventListener('DOMContentLoaded', function () {
        const catalog = window.CommentEmojiCatalog;
        const emojiFileNames = catalog.names;
        const emojiPathPrefix = catalog.pathPrefix;
        const textarea = document.getElementById('aaa');
        const editableDiv = document.getElementById('comment-editable');
        const emojiButton = document.getElementById('emoji-button');
        const emojiPanel = document.getElementById('emoji-panel');
        emojiButton.setAttribute('type', 'button');
        emojiButton.setAttribute('aria-expanded', 'false');
        emojiButton.setAttribute('aria-controls', 'emoji-panel');

        let emojiLoaded = false;

        // 动态调整留言框高度：<script data-auto-height="200,300"> 时输入框随内容在这个范围里长高（文章页）；
        // 不写就不调，高度交给样式（留言板）
        var autoHeight = parseAutoHeight(editorScript && editorScript.dataset.autoHeight);
        var adjustCommentEditableHeight = autoHeight
            ? window.CommentEditable.autoHeight(editableDiv, autoHeight.min, autoHeight.max)
            : function () {};

        // 同步内容函数 - 将 contenteditable 内容同步到 textarea
        function syncContentToTextarea() {
            textarea.value = window.CommentEditable.serialize(editableDiv);
            adjustCommentEditableHeight();
        }

        if (window.CommentStickerPicker
            && typeof window.CommentStickerPicker.attach === 'function') {
            window.CommentStickerPicker.attach({
                editor: editableDiv,
                textarea: textarea,
                anchor: emojiButton,
                onChange: syncContentToTextarea
            });
        }

        // 监听输入事件
        editableDiv.addEventListener('input', syncContentToTextarea);

        // 表情面板里的一格（图片懒加载）
        function createEmojiItem(file) {
            const emojiItem = document.createElement('div');
            emojiItem.className = 'emoji-item';
            emojiItem.innerHTML = `<img src="${emojiPathPrefix}${file}.png" alt="${file}" loading="lazy">`;
            emojiItem.dataset.emoji = file;
            return emojiItem;
        }

        // 生成表情面板：第一次打开时才建（DocumentFragment 一次插入）
        function generateEmojiPanel() {
            const fragment = document.createDocumentFragment();
            emojiFileNames.forEach(file => fragment.appendChild(createEmojiItem(file)));
            emojiPanel.appendChild(fragment);
        }

        function renderRecentEmojis() {
            if (!window.CommentEmojiRecent) return;
            window.CommentEmojiRecent.render(emojiPanel, emojiFileNames, createEmojiItem);
        }

        // Esc 收起表情面板，焦点回到表情按钮（以前只能再点一次按钮或点别处）
        document.addEventListener('keydown', function (e) {
            if (e.key === 'Escape' && emojiPanel.classList.contains('active')) {
                emojiPanel.classList.remove('active');
                emojiButton.setAttribute('aria-expanded', 'false');
                emojiButton.focus({preventScroll: true});
            }
        });

        // 显示/隐藏表情面板
        emojiButton.addEventListener('click', function (e) {
            e.preventDefault();
            e.stopPropagation();

            // Lazy load on first click
            if (!emojiLoaded) {
                generateEmojiPanel();
                emojiLoaded = true;
            }

            emojiPanel.classList.toggle('active');
            this.setAttribute(
                'aria-expanded',
                emojiPanel.classList.contains('active') ? 'true' : 'false');
            // 每次打开刷新「最近用过」；面板开着时不动，免得表情在指尖下挪位
            if (emojiPanel.classList.contains('active')) {
                renderRecentEmojis();
            }

        });

        // 按下表情时别让输入框失焦，否则光标位置丢了，表情会插到末尾
        emojiPanel.addEventListener('mousedown', function (e) {
            if (e.target.closest('.emoji-item')) {
                e.preventDefault();
            }
        });

        // 表情选择事件 - 插入图片到 contenteditable
        emojiPanel.addEventListener('click', function (e) {
            if (e.target.classList.contains('emoji-item') || e.target.parentElement.classList.contains('emoji-item')) {
                const emojiItem = e.target.classList.contains('emoji-item') ?
                    e.target : e.target.parentElement;
                const emojiName = emojiItem.dataset.emoji;
                if (window.CommentEmojiRecent) window.CommentEmojiRecent.remember(emojiName);

                window.CommentEditable.insertAtCaret(editableDiv, window.CommentEditable.emojiImage(emojiName));
                syncContentToTextarea();
            }
        });

        // 点击页面其他地方关闭表情面板
        document.addEventListener('click', function (e) {
            if (!emojiPanel.contains(e.target) && e.target !== emojiButton) {
                emojiPanel.classList.remove('active');
                emojiButton.setAttribute('aria-expanded', 'false');
            }
        });

    });
})();
