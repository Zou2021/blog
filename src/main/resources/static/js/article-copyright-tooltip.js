/* 文末版权声明：手机上点按显示完整文字。
   （2026-10-09 前叫 extracted/pinghsu-post-10.js，从云笺模板的内联脚本抽出来的） */
document.addEventListener('DOMContentLoaded', function () {
        const copyrightTexts = document.querySelectorAll('.copyright-text');
        let activeTooltip = null; // 记录当前激活的提示框

        // 通用函数：创建/更新提示框
        function showTooltip(element) {
            const text = element.title;
            if (!text) return;

            // 移除旧的提示框
            if (activeTooltip) {
                activeTooltip.remove();
            }

            // 创建新提示框
            const tooltip = document.createElement('div');
            tooltip.className = 'copyright-tooltip';
            tooltip.textContent = text;
            document.body.appendChild(tooltip);

            // 计算位置（在元素下方居中显示）
            const rect = element.getBoundingClientRect();
            const top = rect.bottom + window.scrollY + 8; // 元素底部 + 滚动距离 + 间距
            const left = rect.left + window.scrollX + (rect.width / 2); // 元素中心水平位置
            tooltip.style.left = `${left}px`;
            tooltip.style.top = `${top}px`;

            // 自动消失（3秒后）
            setTimeout(() => {
                tooltip.remove();
                activeTooltip = null;
            }, 3000);

            activeTooltip = tooltip;
        }

        // 区分设备类型：移动端用点击触发，桌面端用悬停
        const isMobile = 'ontouchstart' in window || window.matchMedia('(max-width: 768px)').matches;

        copyrightTexts.forEach(element => {
            if (isMobile) {
                // 移动端：点击触发提示框
                element.addEventListener('click', function (e) {
                    e.preventDefault(); // 防止可能的链接跳转（如果有的话）
                    showTooltip(this);
                });
            } else {
                // 桌面端：保留原生悬停（可选：如果需要悬停时不截断文本，取消注释下面的CSS）
                // 注意：原生title的样式无法自定义，所以如果需要更美观的提示，可移除原生title，用JS模拟悬停
            }
        });

        // 点击页面其他区域关闭提示框（移动端）
        document.addEventListener('click', function (e) {
            if (activeTooltip && !e.target.closest('.copyright-text')) {
                activeTooltip.remove();
                activeTooltip = null;
            }
        });

    });
