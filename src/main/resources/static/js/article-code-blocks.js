/* 文章代码块：语言标签、复制按钮、长代码折叠；等 Mermaid 出图后再处理剩下的块（window.articleContentSettled）。
   （2026-10-09 前叫 extracted/pinghsu-post-12.js，从云笺模板的内联脚本抽出来的） */
// --- ADDED: Code Block Enhancement Logic (With Folding & Copy) ---
    // Configuration
    var CODE_BLOCK_CONFIG = {
        maxLines: 10,           // Default lines to show
        animDuration: 400,      // Animation duration in ms
        lineHeightRatio: 1.6    // Fallback line-height ratio
    };
    // 代码块左上角的语言标签：同一种语言的几种写法统一成一个名字，和下面按内容猜出来的标签（JS、SHELL……）保持一致
    var CODE_LANGUAGE_ALIASES = {
        javascript: 'JS', js: 'JS', typescript: 'TS', ts: 'TS',
        bash: 'SHELL', sh: 'SHELL', shell: 'SHELL', zsh: 'SHELL',
        yml: 'YAML', 'pom.xml': 'XML', mysql: 'SQL', md: 'MARKDOWN',
        plaintext: 'TEXT', plain: 'TEXT', txt: 'TEXT'
    };

    // 处理代码块的函数，可被复用；skip(code) 返回 true 的块留着不动（Mermaid 源码块）
    function processCodeBlocks(container, skip) {
        // 如果没有指定容器，则处理整个文档
        container = container || document;

        // Find all pre code blocks within the container
        var codeBlocks = container.querySelectorAll('pre code');
        var blocks = [];

        codeBlocks.forEach(function (code) {
            var pre = code.parentNode;

            // Skip if already processed
            if (pre.parentNode.classList.contains('code-body') || pre.closest('.article-mermaid')) return;
            if (skip && skip(code)) return;

            // 1. Detect Language
            function detectLanguage(el) {
                var classes = el.className || '';
                // 后台发文用的 marked 输出的是 lang-xxx，别的来源多是 language-xxx，两种都要认；
                // 以前只认 language-，全站 2400 多个标了语言的代码块都退回按内容猜（Java 不含 public class 就显示 TEXT）
                var match = classes.match(/(?:^|\s)(?:language|lang)-([\w+#.-]+)/i);
                if (match && match[1]) return CODE_LANGUAGE_ALIASES[match[1].toLowerCase()] || match[1];

                var text = (el.textContent || '').trim();
                var tests = [
                    {name: 'JAVA', re: /\b(public\s+class|System\.out\.println)\b/},
                    {name: 'JS', re: /\b(function|const|let|=>|console\.log)\b/},
                    {name: 'TS', re: /\binterface\s+\w+|type\s+\w+\s*=|:?\s*string\b/},
                    {name: 'HTML', re: /<\s*html/i},
                    {name: 'CSS', re: /\b(display|position|color)\s*:/},
                    {name: 'PYTHON', re: /\b(def\s+\w+|import\s+\w+)\b/},
                    {name: 'GO', re: /\bpackage\s+\w+|func\s+\w+\(/},
                    {name: 'SHELL', re: /^#!\/bin\/|\b(echo|ls|pwd)\b/}
                ];
                for (var i = 0; i < tests.length; i++) {
                    if (tests[i].re.test(text)) return tests[i].name;
                }
                return 'TEXT';
            }

            var lang = detectLanguage(code);

            // 2. Create Wrapper Structure
            var wrapper = document.createElement('div');
            wrapper.className = 'code-wrapper';

            var header = document.createElement('div');
            header.className = 'code-header';

            var langSpan = document.createElement('span');
            langSpan.className = 'code-lang';
            langSpan.textContent = lang.toUpperCase();
            header.appendChild(langSpan);

            var copyBtn = document.createElement('button');
            copyBtn.className = 'code-copy';
            copyBtn.textContent = '复制';
            header.appendChild(copyBtn);

            var body = document.createElement('div');
            body.className = 'code-body';

            // DOM Manipulation
            pre.parentNode.insertBefore(wrapper, pre);
            body.appendChild(pre);
            wrapper.appendChild(header);
            wrapper.appendChild(body);
            blocks.push({code: code, pre: pre, wrapper: wrapper, body: body, copyBtn: copyBtn});
        });

        // 3. Folding Logic：全部包好以后统一量、统一折叠。以前包一块就读一次样式和高度，
        // 每次读都要把整页重排一遍，长文章十几个代码块在手机上要卡上百毫秒
        blocks.forEach(function (block) {
            // Calculate limit height
            var computedStyle = window.getComputedStyle(block.code);
            var fontSize = parseFloat(computedStyle.fontSize) || 14;
            var lineHeightStr = computedStyle.lineHeight;
            var lineHeight = (lineHeightStr === 'normal') ? (fontSize * CODE_BLOCK_CONFIG.lineHeightRatio) : parseFloat(lineHeightStr);

            // Pre padding (approx 32px total)
            var preComputed = window.getComputedStyle(block.pre);
            var padding = (parseFloat(preComputed.paddingTop) || 16) + (parseFloat(preComputed.paddingBottom) || 16);

            block.limitHeight = (CODE_BLOCK_CONFIG.maxLines * lineHeight) + padding;
            block.actualHeight = block.pre.offsetHeight;
            block.scrollsX = block.pre.scrollWidth > block.pre.clientWidth + 1;
        });

        blocks.forEach(function (block) {
            var code = block.code, wrapper = block.wrapper, body = block.body, copyBtn = block.copyBtn;
            var limitHeight = block.limitHeight;

            // 一行放不下、要左右滚的代码块得能用键盘聚焦，否则只用键盘的人看不到被截掉的后半行
            if (block.scrollsX) {
                block.pre.tabIndex = 0;
            }

            // Apply folding if content exceeds limit
            if (block.actualHeight > limitHeight + 20) { // Add buffer
                wrapper.classList.add('collapsed');
                body.style.maxHeight = limitHeight + 'px';

                // Create Expand Button
                var expandBtn = document.createElement('div');
                expandBtn.className = 'code-expand-btn';
                expandBtn.setAttribute('role', 'button');
                expandBtn.setAttribute('aria-expanded', 'false');
                // 名称直接取按钮上的字（展开全部 / 收起代码）；以前固定的「展开代码」和显示的字对不上，收起时也不变。
                // div 本身不能用键盘聚焦，补 tabindex 和回车/空格
                expandBtn.tabIndex = 0;
                expandBtn.addEventListener('keydown', function (e) {
                    if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault();
                        expandBtn.click();
                    }
                });
                var iconSvg = '<svg viewBox="0 0 24 24" width="16" height="16" stroke="currentColor" stroke-width="2" fill="none" stroke-linecap="round" stroke-linejoin="round" style="display:inline-block; vertical-align:middle;"><polyline points="6 9 12 15 18 9"></polyline></svg>';
                expandBtn.innerHTML = '<i>' + iconSvg + '</i><span>展开全部</span>';

                wrapper.appendChild(expandBtn);

                // Toggle Logic with Throttle
                var isAnimating = false;
                expandBtn.addEventListener('click', function () {
                    if (isAnimating) return;
                    isAnimating = true;

                    var isCollapsed = wrapper.classList.contains('collapsed');

                    if (isCollapsed) {
                        // Expand
                        wrapper.classList.remove('collapsed');
                        body.style.maxHeight = body.scrollHeight + 'px';
                        expandBtn.setAttribute('aria-expanded', 'true');
                        expandBtn.querySelector('span').textContent = '收起代码';
                    } else {
                        // Collapse
                        wrapper.classList.add('collapsed');
                        body.style.maxHeight = limitHeight + 'px';
                        expandBtn.setAttribute('aria-expanded', 'false');
                        expandBtn.querySelector('span').textContent = '展开全部';
                    }

                    // Reset throttle
                    setTimeout(function () {
                        isAnimating = false;
                    }, CODE_BLOCK_CONFIG.animDuration);
                });
            }

            // 4. Copy Event
            copyBtn.addEventListener('click', function (e) {
                e.stopPropagation();
                var text = code.innerText;
                navigator.clipboard.writeText(text).then(function () {
                    copyBtn.textContent = '已复制';
                    setTimeout(function () {
                        copyBtn.textContent = '复制';
                    }, 2000);
                }).catch(function (err) {
                    console.error('Copy failed', err);
                    copyBtn.textContent = '失败';
                });
            });
        });
    }

    // 代码块美化（加标题栏、行号、折叠）会改变代码块的高度。普通代码块已提前到 DOMContentLoaded 处理，
    // 这里兜的是 Mermaid 画完后剩下的块：视口上方的块一变高，正在读的段落就被顶走（实测一次 49px）。
    // 改之前记下视口顶部那个正文块的位置，改完同步把滚动量补回去。窄屏是 body 自己在滚。
    function keepReadingPosition(mutate) {
        var article = document.getElementById('article-content');
        var anchor = null;
        var anchorTop = 0;
        var anchorBottom = false;
        if (article) {
            // 优先取完整落在视口顶边之下的第一块；跨在顶边上的那块自己被替换时会脱离文档，当不了锚
            for (var i = 0; i < article.children.length; i++) {
                var rect = article.children[i].getBoundingClientRect();
                if (rect.bottom <= 0) {
                    continue;
                }
                if (rect.top >= window.innerHeight) {
                    break;
                }
                if (!anchor || rect.top >= 0) {
                    anchor = article.children[i];
                    anchorTop = rect.top;
                }
                if (rect.top >= 0) {
                    break;
                }
            }
            // 整篇正文都在视口上方（读者在看评论）：以正文底边为锚，正文变高变矮都不推走评论
            var articleRect = article.getBoundingClientRect();
            if (!anchor && articleRect.bottom <= 0) {
                anchor = article;
                anchorTop = articleRect.bottom;
                anchorBottom = true;
            }
        }
        mutate();
        if (!anchor || !anchor.isConnected) {
            return;
        }
        var now = anchor.getBoundingClientRect();
        var shift = (anchorBottom ? now.bottom : now.top) - anchorTop;
        if (Math.abs(shift) >= 1) {
            var body = document.body;
            var root = document.scrollingElement || document.documentElement;
            var scroller = body.scrollHeight > body.clientHeight + 1
                && root.scrollHeight <= root.clientHeight + 1 ? body : root;
            // html/body 声明了 scroll-behavior: smooth，直接赋值会变成动画（正文先被甩走再滑回），
            // 补偿必须瞬时完成。
            var previous = scroller.style.scrollBehavior;
            scroller.style.scrollBehavior = 'auto';
            scroller.scrollTop += shift;
            scroller.style.scrollBehavior = previous;
        }
    }

    // 页面加载完成后处理所有代码块
    // Mermaid 出图和代码块美化（长代码折叠成 10 行）都会改变正文高度。
    // window.articleContentSettled 在两者都做完后兑现，评论深链等它再定位，一次落到位。
    function initArticleCodeBlocks() {
        var mermaidRender = window.renderArticleMermaid;
        if (typeof mermaidRender !== 'function') {
            processCodeBlocks();
            window.articleContentSettled = Promise.resolve();
            return;
        }

        // 普通代码块现在就折叠，Mermaid 源码块留给 Mermaid。原来要等 Mermaid 全部画完才折叠，
        // 读者这时已经往下读了，长代码一折叠正文上方少几千像素（实测 4000px），正在读的内容被甩走。
        processCodeBlocks(document, window.isExplicitMermaidCode);

        window.articleContentSettled = Promise.resolve(mermaidRender(document))
            .catch(function (error) {
                console.error('[ArticleMermaid] initialization failed', error);
            })
            .finally(function () {
                keepReadingPosition(processCodeBlocks);
            });
    }

    document.addEventListener('DOMContentLoaded', initArticleCodeBlocks);
