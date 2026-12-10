/*
 * 表情面板的「最近用过」。
 *
 * 文章页、留言板的主输入框和两处回复弹窗各有一份表情面板（emoji-panel），
 * 这里只负责记录与生成「最近用过」那一段，插入逻辑仍由各自的脚本处理：
 *   - remember(name)：选中一个表情时调用，最新的排最前，最多 14 个（手机上两行）
 *   - render(grid, validNames, createItem)：主输入框每次打开面板时调用，
 *     在网格最前面放「最近用过」标题 + 表情 +「全部表情」标题；没有记录就什么都不放
 *   - markup(validNames, itemHtml)：回复弹窗是拼模板字符串建的，直接要一段 HTML
 *
 * 记录存 localStorage，隐私模式等读写失败时当作没有记录。
 * 只认当前面板里存在的表情名，表情下线后旧记录自动消失。
 */
(function (window, document) {
    'use strict';

    var STORAGE_KEY = 'comment-emoji-recent';
    var LIMIT = 14;
    var MARKER = 'data-emoji-recent';

    function read(validNames) {
        try {
            var list = JSON.parse(window.localStorage.getItem(STORAGE_KEY) || '[]');
            if (!Array.isArray(list)) {
                return [];
            }
            return list.filter(function (name) {
                return typeof name === 'string'
                    && (!validNames || validNames.indexOf(name) >= 0);
            }).slice(0, LIMIT);
        } catch (ignored) {
            return [];
        }
    }

    function remember(name) {
        if (!name) {
            return;
        }
        try {
            var list = read(null).filter(function (existing) {
                return existing !== name;
            });
            list.unshift(name);
            window.localStorage.setItem(STORAGE_KEY, JSON.stringify(list.slice(0, LIMIT)));
        } catch (ignored) {
            // 存不了就只是没有「最近用过」
        }
    }

    function title(text) {
        var node = document.createElement('div');
        node.className = 'emoji-section-title';
        node.setAttribute(MARKER, 'true');
        node.textContent = text;
        return node;
    }

    function render(grid, validNames, createItem) {
        if (!grid) {
            return;
        }
        Array.prototype.slice.call(grid.querySelectorAll('[' + MARKER + ']'))
            .forEach(function (node) {
                node.parentNode.removeChild(node);
            });
        var names = read(validNames);
        if (!names.length) {
            return;
        }
        var fragment = document.createDocumentFragment();
        fragment.appendChild(title('最近用过'));
        names.forEach(function (name) {
            var item = createItem(name);
            item.setAttribute(MARKER, 'true');
            fragment.appendChild(item);
        });
        fragment.appendChild(title('全部表情'));
        grid.insertBefore(fragment, grid.firstChild);
    }

    function markup(validNames, itemHtml) {
        var names = read(validNames);
        if (!names.length) {
            return '';
        }
        return '<div class="emoji-section-title">最近用过</div>'
            + names.map(itemHtml).join('')
            + '<div class="emoji-section-title">全部表情</div>';
    }

    window.CommentEmojiRecent = {
        remember: remember,
        read: read,
        render: render,
        markup: markup
    };
}(window, document));

// 表情图加载完再显示（见 comment-photo.css 的占位底）：几份表情面板实现各自建 img，这里在捕获阶段统一收 load / error
(function () {
    function mark(event) {
        var img = event.target;
        if (img && img.tagName === 'IMG' && img.parentElement && img.parentElement.classList.contains('emoji-item')) {
            img.classList.add('is-loaded');
        }
    }
    document.addEventListener('load', mark, true);
    document.addEventListener('error', mark, true);
    // 在本脚本之前就生成好、图也已经到了的，load 早就发过了：现在、DOMContentLoaded、load 各扫一遍
    function sweep() {
        document.querySelectorAll('.emoji-item img:not(.is-loaded)').forEach(function (img) {
            if (img.complete) img.classList.add('is-loaded');
        });
    }
    sweep();
    document.addEventListener('DOMContentLoaded', sweep);
    window.addEventListener('load', sweep);
}());
