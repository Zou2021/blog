/**
 * 后台编辑器的数学公式保护：在 simplemde.markdown()（marked）之前把公式摘出来，渲染完再放回去。
 *
 * 不摘的话 marked 会把公式当 Markdown 解析：`D_1 \Vert D_2` 里的下划线变成 <em>，
 * `\{` `\\` 的反斜杠被吃掉，行首的 `+ ` 变成列表（S3 那篇的 ETag 公式就是这样坏的）。
 *
 * 支持的写法（代码块、行内代码、缩进四格的行里一律不认）：
 *   $$ ... $$ 与 \[ ... \]   独立公式，可跨行
 *   $...$     与 \( ... \)   行内公式；$ 规则在 pandoc 的基础上收紧：开头 $ 后不能是空白、前面不能紧挨字母数字或 / " ' = *，
 *                             结尾 $ 前不能是空白、后面不能紧跟字母数字或 /；内容去掉 \text{...} 后不能含中文，
 *                             且要么是单个符号，要么带运算符或 LaTeX 记号（老文章里「$var1/$var2」「($2a$)」这类不会误判）。
 *
 * 产出：<span class="math-inline">TeX</span> / <div class="math-display">TeX</div>（TeX 已做 HTML 转义），
 * 前台 article-math.js 按需加载 KaTeX 渲染；没有脚本时读者看到的是 TeX 原文。
 *
 * 同一份代码在 Node 里用来给已有文章重新生成 HTML（module.exports.protect / restore）。
 *
 * 顺带一件 marked 之前的修正（guardAutolinks）：裸写的网址会一直认到下一个空白，后面紧跟的全角标点、中文和 **加粗** 都被吞进链接
 * （「…CompressedOops）。32bit最大寻址空间…」整段成了一个打不开的地址）。网址里遇到全角标点就在它前面收住，写成 <网址>，
 * 后面的文字照常解析。只认全角标点：地址本身带中文（维基词条、搜索词）的不动；网址后面直接跟汉字的分不清，正文里补空格。
 */
(function (root) {
    'use strict';

    var PLACEHOLDER = 'MDMATHPLACEHOLDER';
    var CJK = /[\u3000-\u303f\u3400-\u9fff\uff00-\uffef]/;

    function escapeHtml(text) {
        return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
    }

    function looksLikeInlineMath(tex) {
        var bare = tex.replace(/\\(?:text|mathrm|textrm|operatorname|mbox)\s*\{[^{}]*\}/g, '');
        if (CJK.test(bare)) {
            return false;
        }
        // 单个符号（$E$、$n$、$μ$）或带运算/LaTeX 记号的才算；「$2a$」这种纯字母数字串不算
        return /^\S$/.test(bare.trim()) || /[\\^_=+\-*\/<>(){}|]/.test(bare);
    }

    /** 把代码区域换成等长的占位，只在剩下的文字里找公式。 */
    function maskCode(src) {
        var lines = src.split('\n');
        var masked = [];
        var fence = null;
        for (var i = 0; i < lines.length; i++) {
            var line = lines[i];
            var open = /^ {0,3}(`{3,}|~{3,})/.exec(line);
            if (fence) {
                var close = /^ {0,3}(`{3,}|~{3,})\s*\r?$/.exec(line);
                if (close && close[1].charAt(0) === fence.charAt(0) && close[1].length >= fence.length) {
                    fence = null;
                }
                masked.push(true);
            } else if (open) {
                fence = open[1];
                masked.push(true);
            } else {
                masked.push(/^(?: {4}|\t)/.test(line));
            }
        }
        var out = '';
        for (var j = 0; j < lines.length; j++) {
            out += masked[j] ? lines[j].replace(/[^\r]/g, '\u0001') : lines[j];
            if (j < lines.length - 1) {
                out += '\n';
            }
        }
        // 行内代码：`...`、``...``，不跨空行
        return out.replace(/(`+)(?:(?!\n\s*\n)[\s\S])*?[^`]\1(?!`)/g, function (m) {
            return m.replace(/[^\n\r]/g, '\u0001');
        });
    }

    var PATTERNS = [
        { re: /\$\$([\s\S]+?)\$\$/g, delim: 2, display: true },
        { re: /\\\[([\s\S]+?)\\\]/g, delim: 2, display: true },
        { re: /\\\(([\s\S]+?)\\\)/g, delim: 2, display: false },
        { re: /(?<![\\$A-Za-z0-9\/"'=*])\$(?![\s$])((?:\\.|[^$\\\n])+?)(?<!\s)\$(?![A-Za-z0-9\/])/g, delim: 1, display: false, check: looksLikeInlineMath }
    ];

    function protect(src) {
        var list = [];
        var text = src;
        PATTERNS.forEach(function (pattern) {
            var scan = maskCode(text);
            var pieces = [];
            var last = 0;
            var m;
            pattern.re.lastIndex = 0;
            while ((m = pattern.re.exec(scan)) !== null) {
                var original = text.substr(m.index, m[0].length);
                var tex = original.slice(pattern.delim, original.length - pattern.delim);
                if (m[0].indexOf('\u0001') >= 0 || !tex.trim() || (pattern.check && !pattern.check(tex))) {
                    continue;
                }
                pieces.push(text.slice(last, m.index));
                pieces.push(PLACEHOLDER + list.length + 'X');
                list.push({ tex: tex.replace(/\r/g, '').trim(), display: pattern.display });
                last = m.index + m[0].length;
            }
            pieces.push(text.slice(last));
            text = pieces.join('');
        });
        return { text: text, list: list };
    }

    // 全角标点：CJK 符号与标点、全角符号（不含全角字母数字）、弯引号、省略号、破折号
    var FULLWIDTH_PUNCT = /[\u3000-\u303f\uff01-\uff0f\uff1a-\uff20\uff3b-\uff40\uff5b-\uff65\u2018\u2019\u201c\u201d\u2026\u2014]/;

    function guardAutolinks(src) {
        var scan = maskCode(src);
        // 前面是 < ( [ 引号 = / 或字母数字的不算裸网址（已是 <网址>、[文字](网址)、HTML 属性、单词中间）
        var re = /(^|[^<(\[\w"'=\/\\])(https?:\/\/[^\s<\u0001]+)/g;
        var out = '';
        var last = 0;
        var m;
        while ((m = re.exec(scan)) !== null) {
            var start = m.index + m[1].length;
            var url = src.substr(start, m[2].length);
            var cut = url.search(FULLWIDTH_PUNCT);
            if (cut < 0) {
                continue;
            }
            // 「**网址**）」：结尾的强调符号留在外面，否则 <> 把 ** 包进去，加粗就配不上对了
            while (cut > 0 && '*_~'.indexOf(url.charAt(cut - 1)) >= 0) {
                cut--;
            }
            if (cut > url.indexOf('//') + 2) {
                out += src.slice(last, start) + '<' + url.slice(0, cut) + '>';
                last = start + cut;
            }
            // 从标点处接着找：「网址，备用链接：网址）」后一个网址也要收住
            re.lastIndex = start + cut;
        }
        return out + src.slice(last);
    }

    function restore(html, list) {
        if (!list.length) {
            return html;
        }
        function render(item) {
            var tex = escapeHtml(item.tex);
            return item.display ? '<div class="math-display">' + tex + '</div>'
                : '<span class="math-inline">' + tex + '</span>';
        }
        html = html.replace(new RegExp('<p>' + PLACEHOLDER + '(\\d+)X</p>', 'g'), function (m, index) {
            var item = list[+index];
            return item.display ? render(item) : m;
        });
        return html.replace(new RegExp(PLACEHOLDER + '(\\d+)X', 'g'), function (m, index) {
            var item = list[+index];
            if (!item) {
                return m;
            }
            // 段落中间的独立公式：div 不能嵌进 <p>，换成块级显示的 span
            return item.display ? '<span class="math-display">' + escapeHtml(item.tex) + '</span>' : render(item);
        });
    }

    var api = { protect: protect, restore: restore, guardAutolinks: guardAutolinks };
    if (typeof module === 'object' && module.exports) {
        module.exports = api;
    }
    if (root && root.SimpleMDE && root.SimpleMDE.prototype && !root.SimpleMDE.prototype.__mathProtected) {
        var markdown = root.SimpleMDE.prototype.markdown;
        root.SimpleMDE.prototype.markdown = function (text) {
            var protectedText = protect(text || '');
            return restore(markdown.call(this, guardAutolinks(protectedText.text)), protectedText.list);
        };
        root.SimpleMDE.prototype.__mathProtected = true;
    }
    if (root) {
        root.MarkdownMath = api;
    }
})(typeof window !== 'undefined' ? window : null);
