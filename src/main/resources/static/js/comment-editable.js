/* 评论输入框（contenteditable）的共用操作：主输入框（comment-main-editor.js）和回复弹窗（comment-core.js）都用这一份。
   2026-10-09 从两处几乎一样的拷贝合并：
   - serialize(editor)：编辑框内容转成提交用的纯文本（表情 [:名字:]、表情包 [:sticker:…:]、照片由 comment-sticker-picker.js 处理）
   - insertAtCaret(editor, node)：在光标处插入节点；光标不在编辑框里时插到末尾，聚焦时不滚动页面
   - autoHeight(editor, min, max)：返回一个函数，调用后下一帧把编辑框高度调到内容高度（夹在 min~max 之间）
   - emojiImage(name)：编辑框里的系统表情图片 */
(function (window, document) {
    'use strict';

    function serialize(editor) {
        return window.CommentStickerPicker.serializeEditor(editor);
    }

    function focusWithoutScroll(editor) {
        if (window.PageScrollStability) {
            window.PageScrollStability.focusWithoutScrolling(editor, window.PageScrollStability.capture());
        } else {
            editor.focus({preventScroll: true});
        }
    }

    function caretAtEnd(editor, selection) {
        var range = document.createRange();
        range.selectNodeContents(editor);
        range.collapse(false);
        selection.removeAllRanges();
        selection.addRange(range);
        return range;
    }

    function insertAtCaret(editor, node) {
        var selection = window.getSelection();
        if (!selection.rangeCount) {
            focusWithoutScroll(editor);
            editor.appendChild(node);
            caretAtEnd(editor, selection);
            return;
        }
        var range = selection.getRangeAt(0);
        if (!editor.contains(range.commonAncestorContainer)) {
            focusWithoutScroll(editor);
            range = caretAtEnd(editor, selection);
        }
        range.deleteContents();
        range.insertNode(node);
        range.setStartAfter(node);
        range.setEndAfter(node);
        selection.removeAllRanges();
        selection.addRange(range);
    }

    // 高度只在 [min, max] 之间变化，绝大多数击键根本不会改变它。但 height='auto' 之后立刻读 scrollHeight 是强制同步布局，
    // 绑在 input 上就等于每敲一个字回流一次。这里合到下一帧再量。
    function autoHeight(editor, min, max) {
        var ticking = false;
        function measure() {
            editor.style.height = 'auto';
            editor.style.height = Math.max(min, Math.min(editor.scrollHeight, max)) + 'px';
        }
        return function adjust() {
            if (ticking) return;
            ticking = true;
            window.requestAnimationFrame(function () {
                ticking = false;
                measure();
            });
        };
    }

    // 尺寸由样式控制（手机 32px、电脑 38px；留言板统一 32px）
    function emojiImage(name) {
        var img = document.createElement('img');
        img.src = window.CommentEmojiCatalog.src(name);
        img.alt = name;
        img.className = 'emoji-inline';
        img.dataset.emoji = name;
        return img;
    }

    window.CommentEditable = {
        serialize: serialize,
        insertAtCaret: insertAtCaret,
        autoHeight: autoHeight,
        emojiImage: emojiImage
    };
})(window, document);
