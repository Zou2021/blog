// 初始化清除按钮功能（支持静态和动态创建的输入框）
    function initClearButton(input) {
        const container = input.closest('.ui.left.icon.input');
        if (!container) return;

        const clearSpan = container.querySelector('.clear-input');
        if (!clearSpan) return;

        // 检查输入框是否非空，如果是，则显示清除图标
        if (input.value) {
            clearSpan.style.display = 'block';
        }

        // 输入事件
        input.addEventListener('input', function () {
            if (this.value) {
                clearSpan.style.display = 'block';
            } else {
                clearSpan.style.display = 'none';
            }
        });

        // 聚焦事件
        input.addEventListener('focus', function () {
            if (this.value) {
                clearSpan.style.display = 'block';
            }
        });

        // 失焦事件（延迟隐藏，以便点击清除按钮）
        input.addEventListener('blur', function () {
            setTimeout(function () {
                if (!input.value) {
                    clearSpan.style.display = 'none';
                }
            }, 200);
        });

        // 清除按钮点击事件
        clearSpan.addEventListener('click', function (event) {
            event.stopPropagation();
            input.value = '';
            input.dispatchEvent(new Event('input', {bubbles: true}));
            clearSpan.style.display = 'none';
            input.focus();
        });
    }

    document.addEventListener('DOMContentLoaded', function () {
        // 初始化页面上已有的输入框
        const inputs = document.querySelectorAll('.ui.left.icon.input input');
        inputs.forEach(initClearButton);
    });

    // 为动态创建的回复框提供初始化函数
    window.initReplyClearButtons = function (replyModal) {
        if (!replyModal) return;
        const inputs = replyModal.querySelectorAll('.ui.left.icon.input input');
        inputs.forEach(initClearButton);
    };
