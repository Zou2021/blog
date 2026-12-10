/**
 * 文章里的数学公式：后台 markdown-math.js 把 $...$ / $$...$$ 存成
 * <span class="math-inline">TeX</span> / <div class="math-display">TeX</div>，这里按需加载 KaTeX 渲染。
 *
 * 505 篇文章里只有个位数带公式，所以先查有没有公式节点，有才去拉 KaTeX（js 约 280 KB、css 23 KB、字体按需）。
 * KaTeX 版本写死，放在自己的七牛副本 assets.example.com（tools/upload-static-libs.sh 按 npm sha512 校验后上传，
 * 该域名 ACAO *，字体跨域可用）。
 *
 * output 用 'html' 而不是默认的 'htmlAndMathml'：MathML 那份是视觉隐藏但仍在 innerText 里，
 * 读者复制或脚本取正文时会得到「6×80×4×3=57606 \times 80 …」这种重复文本——站里那几篇坏公式就是这么来的。
 * 可访问性用 role="math" + aria-label 放 TeX 原文补上。
 *
 * 后台预览 iframe 里也会加载本文件，编辑时调用 window.renderArticleMath(root) 重新渲染。
 */
(function (window, document) {
    'use strict';

    var BASE = 'https://cdn.jsdelivr.net/npm/katex@0.18.9/dist/';
    var SELECTOR = '.math-inline:not([data-math-done]), .math-display:not([data-math-done])';
    var loading = null;

    function injectStyle() {
        if (document.getElementById('article-math-style')) {
            return;
        }
        var style = document.createElement('style');
        style.id = 'article-math-style';
        style.textContent =
            '.math-display{display:block;margin:1.1em 0;padding:2px 0;overflow-x:auto;overflow-y:hidden;text-align:center}' +
            '.math-display .katex-display{margin:0}' +
            '.math-display .katex{font-size:1.12em}' +
            '.math-inline .katex{font-size:1.05em}';
        document.head.appendChild(style);
    }

    function loadKatex() {
        if (window.katex) {
            return Promise.resolve(window.katex);
        }
        if (!loading) {
            loading = new Promise(function (resolve, reject) {
                var link = document.createElement('link');
                link.rel = 'stylesheet';
                link.href = BASE + 'katex-swap.min.css';
                link.crossOrigin = 'anonymous';
                document.head.appendChild(link);
                var script = document.createElement('script');
                script.src = BASE + 'katex.min.js';
                script.crossOrigin = 'anonymous';
                script.onload = function () {
                    window.katex ? resolve(window.katex) : reject(new Error('katex missing'));
                };
                script.onerror = function () {
                    loading = null;
                    reject(new Error('katex load failed'));
                };
                document.head.appendChild(script);
            });
        }
        return loading;
    }

    function render(root) {
        root = root || document;
        var nodes = root.querySelectorAll(SELECTOR);
        if (!nodes.length) {
            return Promise.resolve(0);
        }
        injectStyle();
        return loadKatex().then(function (katex) {
            Array.prototype.forEach.call(nodes, function (el) {
                var tex = el.getAttribute('data-tex') || el.textContent;
                el.setAttribute('data-tex', tex);
                try {
                    katex.render(tex, el, {
                        displayMode: el.classList.contains('math-display'),
                        throwOnError: false,
                        strict: 'ignore',
                        output: 'html'
                    });
                    el.setAttribute('role', 'math');
                    el.setAttribute('aria-label', tex);
                } catch (ignored) {
                    el.textContent = tex;
                }
                el.setAttribute('data-math-done', '1');
            });
            return nodes.length;
        }).catch(function () {
            // KaTeX 拉不下来时保留 TeX 原文，不影响正文阅读
            return 0;
        });
    }

    window.renderArticleMath = render;

    function start() {
        render(document.getElementById('article-content') || document);
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', start);
    } else {
        start();
    }
})(window, document);
