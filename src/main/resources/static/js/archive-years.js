/* 归档页：按年份折叠 / 展开（带高度过渡）。
   （2026-10-09 前叫 extracted/pinghsu-archives-1.js，从云笺模板的内联脚本抽出来的） */
document.addEventListener('DOMContentLoaded', function () {
        // 返回顶部按钮的显隐、点击都由 back-to-top.js 统一处理（原来这里也按 300px 切换，和那边的弹窗判断打架）

        var archiveYears = Array.prototype.slice.call(
            document.querySelectorAll('.archive-index-year')
        );
        var reduceMotion = window.matchMedia &&
            window.matchMedia('(prefers-reduced-motion: reduce)').matches;

        archiveYears.forEach(function (year) {
            var summary = year.querySelector('.archive-index-year-summary');
            var panel = year.querySelector('.archive-index-year-panel');
            if (!summary || !panel) return;

            summary.onclick = function (event) {
                event.preventDefault();
                event.stopPropagation();

                var runningAnimation = year.archiveToggleAnimation;
                if (runningAnimation) {
                    return;
                }

                var shouldExpand = !year.open;
                var currentHeight = year.open ? panel.getBoundingClientRect().height : 0;
                var currentOpacity = year.open
                    ? parseFloat(window.getComputedStyle(panel).opacity || '1')
                    : 0;

                if (reduceMotion || typeof panel.animate !== 'function') {
                    year.open = shouldExpand;
                    year.removeAttribute('data-animation-direction');
                    year.archiveToggleAnimation = null;
                    return;
                }

                if (shouldExpand && !year.open) {
                    year.open = true;
                }

                var targetHeight = shouldExpand ? panel.scrollHeight : 0;
                var targetOpacity = shouldExpand ? 1 : 0;
                year.setAttribute(
                    'data-animation-direction',
                    shouldExpand ? 'opening' : 'closing'
                );
                panel.style.overflow = 'hidden';
                panel.style.willChange = 'height, opacity, transform';

                var animation = panel.animate([
                    {
                        height: currentHeight + 'px',
                        opacity: currentOpacity,
                        transform: currentHeight === 0 ? 'translateY(-6px)' : 'translateY(0)'
                    },
                    {
                        height: targetHeight + 'px',
                        opacity: targetOpacity,
                        transform: targetHeight === 0 ? 'translateY(-6px)' : 'translateY(0)'
                    }
                ], {
                    duration: 320,
                    easing: 'cubic-bezier(.16, 1, .3, 1)'
                });

                year.archiveToggleAnimation = animation;
                animation.onfinish = function () {
                    if (!shouldExpand) {
                        year.open = false;
                    }
                    panel.style.removeProperty('overflow');
                    panel.style.removeProperty('will-change');
                    year.removeAttribute('data-animation-direction');
                    year.archiveToggleAnimation = null;
                };
            };
        });
    });
