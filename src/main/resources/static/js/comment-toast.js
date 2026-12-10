/* 评论区的轻提示：showErrorToast / showSuccessToast（全局函数，文章助手、深链、审核脚本、分页跳转都在用）。
   原来文章页 pinghsu-post-8.js、留言板 pinghsu-links-8.js 各一份，留言板还在 pinghsu-links-4.js 里先定义过一对只打日志的空壳，
   靠后加载的覆盖前面的（2026-10-08 合并）。样式在 components.css / pinghsu-post-head.css / pinghsu-guestbook.css 的 .error-toast、.success-toast。
   文字用 textContent 写入：提示里会拼接口返回的内容，不能当 HTML。 */
(function (window, document) {
    'use strict';

    function show(kind, icon, message, duration) {
        // 同一种提示只留一个，连点不会叠出一串
        var existing = document.querySelector('.' + kind);
        if (existing) {
            existing.remove();
        }
        var toast = document.createElement('div');
        toast.className = kind;
        var iconNode = document.createElement('i');
        iconNode.className = 'fa ' + icon;
        var text = document.createElement('span');
        text.textContent = message == null ? '' : String(message);
        toast.appendChild(iconNode);
        toast.appendChild(document.createTextNode(' '));
        toast.appendChild(text);
        document.body.appendChild(toast);

        // 等一帧再加 show，淡入过渡才会生效
        setTimeout(function () {
            toast.classList.add('show');
        }, 10);
        setTimeout(function () {
            toast.classList.remove('show');
            setTimeout(function () {
                toast.remove();
            }, 300);
        }, duration);
    }

    window.showErrorToast = function (message) {
        show('error-toast', 'fa-exclamation-circle', message, 3000);
    };
    window.showSuccessToast = function (message) {
        show('success-toast', 'fa-check-circle', message, 2000);
    };
})(window, document);
