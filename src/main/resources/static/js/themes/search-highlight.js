// 搜索结果页关键词高亮（纸墨 / 画报共用；云笺仍用自己模板里的内联版本）。
// 模板先写好 window.BLOG_SEARCH_KEYWORD，这里只在标题与摘要里包 <em>。
// 摘要是纯文本，先在原文上匹配再逐段转义，既不会把关键词里的 & < 转丢，也不会让文本里的尖括号变成活标签。
(function () {
    var keyword = window.BLOG_SEARCH_KEYWORD;
    if (!keyword) return;

    function escapeHtml(text) {
        return String(text)
            .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }
    function escapeRegex(s) { return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'); }
    function highlight(text) {
        var source = String(text == null ? '' : text);
        var regex = new RegExp('(' + escapeRegex(keyword) + ')', 'gi');
        var out = '', last = 0, m;
        while ((m = regex.exec(source)) !== null) {
            out += escapeHtml(source.slice(last, m.index)) + '<em>' + escapeHtml(m[0]) + '</em>';
            last = m.index + m[0].length;
            if (m.index === regex.lastIndex) regex.lastIndex++;
        }
        return out + escapeHtml(source.slice(last));
    }

    function run() {
        var titles = document.querySelectorAll('.cat-card-title');
        Array.prototype.forEach.call(titles, function (title) {
            var link = title.querySelector('a');
            var titleText = title.getAttribute('data-title') || title.textContent;
            if (titleText.toLowerCase().indexOf(keyword.toLowerCase()) !== -1) {
                (link || title).innerHTML = highlight(titleText);
            }
            var desc = title.parentElement ? title.parentElement.querySelector('.cat-card-desc') : null;
            if (desc) {
                desc.innerHTML = highlight(title.getAttribute('data-snippet') || title.getAttribute('data-summary') || desc.textContent || '');
            }
        });
    }
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', run); else run();
})();
