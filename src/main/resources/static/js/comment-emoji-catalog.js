/* 系统表情清单与 [:表情:] 解析。原来文章页、留言板的主输入框、回复弹窗、评论解析各抄了一份 128 个名字的清单
   （pinghsu-post-8/9.js、pinghsu-links-4/9.js），2026-10-08 合并成这一份。
   window.CommentEmojiCatalog = { names, pathPrefix, src(name), has(name) }
   window.parseAndReplaceEmoji(element)：把评论正文里的 [:名字:] / [:sticker:…:] 换成图片。
   页面加载完会把已有评论解析一遍；AJAX 加载的回复、刷新后的评论列表由各自的脚本再调用。 */
(function (window, document) {
    'use strict';

    var names = [
        'goutou', 'image_emoticon88@2x', 'image_emoticon95@2x', 'chenqiangluolei', '86@3x', 'ku',
        'yiwen', 'xingxingyan', 'laugh', 'duzui', 'shamate', 'songhua',
        'suanshuang', 'koubi', 'shy', 'huaji', 'yun', 'wugan',
        'heilian', 'bukan', 'xiaogou', 'meng', 'gangaliuhan', 'fu',
        'aixin01', 'qiaoda', 'huanglianganbei', 'guanzhuwo', 'guzhang', 'hufen',
        'jiaolv', 'image_emoticon24@2x', 'image_emoticon26@2x', 'niguolaia', 'pingguo', 'qiqiu',
        'image_emoticon136@2x', 'image_emoticon137@2x', 'hot', 'kuse', 'xigua', 'jiayou',
        'zhenbang', 'hehe', 'kiss', 'lei', 'meigui', 'kisskiss',
        'biaomianweixiao', 'biaomianziya', 'ganfan', 'sun', 'wanan', 'fafa',
        'daxiao', 'shuanQ', '27@3x', 'qiuqiule', 'songxin', 'wuzuixiao',
        'yitouluanma', 'ye', 'hug', 'cheers', 'erha', 'dacall',
        'han', 'guai', 'bixin', 'tanqi', 'six', 'nu',
        'nidongde', 'comeon', 'heixian', 'weiqu', 'baoquan', 'wuyu',
        'waizui@3x', 'chouchang', 'bugaoxing', 'rangwokankan', 'lihua', 'zszj_blbl',
        'aixin', 'xinsui', 'kuanghan', 'huaxin', 'damuzhi', 'aa',
        'bishi', 'rencuo', 'miantian', 'diao', 'zhaxin', 'cake',
        'ok', 'tangping', 'ruo', 'shengli', 'xixi', 'buxixi',
        'a', 'dui', 'jinli', 'jitui', 'image_emoticon45@2x', 'image_emoticon72@2x',
        '10025', 'niu', 'refuse', 'jingku', 'jirou', 'xiaochou@3x',
        'image_emoticon85@2x', 'jingxi', 'huanglianqidao', 'feiji', 'garbage', 'kun',
        'shengqi', 'shi', 'snow', 'tree', 'yuanbao', 'zongzi',
        'horse@3x', 'bulls@3x'
    ];
    var pathPrefix = '/static/img/emoji/';

    function has(name) {
        return names.indexOf(name) >= 0;
    }

    function src(name) {
        return pathPrefix + name + '.png';
    }

    var textMidpoints = Object.create(null);
    function align(element) {
        if (!element || element.classList.contains('comment-media-only')) return;
        var style = window.getComputedStyle(element);
        var font = style.font || [style.fontStyle, style.fontWeight, style.fontSize, style.fontFamily].join(' ');
        if (textMidpoints[font] === undefined) {
            // Measure the browser's real text box and baseline for this font,
            // rather than lifting every emoji by a guessed em offset.
            var probe = document.createElement('div');
            probe.style.cssText = 'position:fixed;left:-10000px;top:0;visibility:hidden;white-space:nowrap;padding:0;border:0;';
            probe.style.font = font;
            var text = document.createElement('span');
            text.textContent = '中Ag';
            var baseline = document.createElement('span');
            baseline.style.cssText = 'display:inline-block;width:0;height:0;padding:0;margin:0;border:0;vertical-align:baseline;';
            probe.appendChild(text);
            probe.appendChild(baseline);
            document.body.appendChild(probe);
            var rect = text.getBoundingClientRect();
            textMidpoints[font] = baseline.getBoundingClientRect().top - (rect.top + rect.bottom) / 2;
            probe.remove();
        }
        element.style.setProperty('--comment-text-midpoint', textMidpoints[font] + 'px');
    }

    function attachmentSeparator(node) {
        return node.nodeType === 3 && !node.nodeValue.trim()
            || node.nodeType === 1 && node.tagName === 'BR';
    }

    function attachmentImage(node) {
        while (node && node.nodeType === 1) {
            if (node.tagName === 'IMG') {
                return node.matches('.emoji-inline, [src*="/emoji/"]') ? null : node;
            }
            if (!node.matches('a, div, p, span:not(.comment-attachment-group)')) return null;
            var children = Array.from(node.childNodes).filter(function (child) {
                return !attachmentSeparator(child);
            });
            node = children.length === 1 ? children[0] : null;
        }
        return null;
    }

    function attachmentKind(image) {
        return image.classList.contains('comment-sticker-inline')
            || (window.CommentStickerPicker && window.CommentStickerPicker.normalizeStickerUrl(image.getAttribute('src')))
            ? 'stickers' : 'photos';
    }

    function trimAttachmentBoundary(node, direction) {
        var sibling = node[direction];
        while (sibling && attachmentSeparator(sibling)) {
            var next = sibling[direction];
            sibling.remove();
            sibling = next;
        }
        if (sibling && sibling.nodeType === 3) {
            sibling.nodeValue = direction === 'previousSibling'
                ? sibling.nodeValue.trimEnd() : sibling.nodeValue.trimStart();
        }
    }

    function fitSimilarPhotos(group) {
        var images = Array.from(group.querySelectorAll('img'));
        function updateRatio() {
            if (images.some(function (img) { return !img.complete; })) return;
            group.removeEventListener('load', updateRatio, true);
            group.removeEventListener('error', updateRatio, true);
            var ratios = images.map(function (img) { return img.naturalWidth / img.naturalHeight; });
            var smallest = Math.min.apply(null, ratios);
            var largest = Math.max.apply(null, ratios);
            // Matching landscape frames also suit wide screenshots. Mixed sets keep the common frame.
            if (smallest >= 1.2 && largest <= 2.4 && largest / smallest < 1.08) {
                group.style.setProperty('--comment-attachment-ratio', largest);
            }
        }
        group.addEventListener('load', updateRatio, true);
        group.addEventListener('error', updateRatio, true);
        updateRatio();
    }

    // Group consecutive attachments. Keep actual text, formatting and links in their original order.
    function layoutAttachments(element) {
        var node = element.firstChild;
        while (node) {
            var image = attachmentImage(node);
            if (!image) {
                if (node.nodeType === 1 && node.matches('div, p, span:not(.comment-attachment-group)')) {
                    layoutAttachments(node);
                }
                node = node.nextSibling;
                continue;
            }

            var kind = attachmentKind(image);
            var group = document.createElement('span');
            group.className = 'comment-attachment-group comment-' + kind;
            trimAttachmentBoundary(node, 'previousSibling');
            element.insertBefore(group, node);

            do {
                var item = document.createElement('span');
                item.className = 'comment-attachment';
                group.appendChild(item);
                if (!image.closest('a')) {
                    image.setAttribute('role', 'button');
                    image.tabIndex = 0;
                    image.setAttribute('aria-label', image.alt || (kind === 'stickers' ? '查看表情包' : '查看图片'));
                }
                if (!image.alt && kind === 'stickers') image.alt = '表情包';
                item.appendChild(node);

                var next = group.nextSibling;
                while (next && attachmentSeparator(next)) next = next.nextSibling;
                var nextImage = attachmentImage(next);
                if (!nextImage || attachmentKind(nextImage) !== kind) break;
                trimAttachmentBoundary(group, 'nextSibling');
                node = next;
                image = nextImage;
            } while (node);

            group.dataset.count = group.childElementCount;
            if (kind === 'photos' && group.childElementCount > 1) fitSimilarPhotos(group);
            trimAttachmentBoundary(group, 'nextSibling');
            node = group.nextSibling;
        }
    }

    // 只把 [:表情:] / [:sticker:…:] 换成图片，不能先把 &lt; &gt; &amp; 解码回尖括号再写回 innerHTML：
    // 服务端存的是转义后的文字，解码就等于把评论里写的 <img onerror=…> 变成真标签执行（10-08 存储型 XSS）。
    // 评论照片、表情包这类安全图片服务端渲染时已经还原成真正的 <img>（CommentContentHtml.normalizeStoredHtml）。
    function parseAndReplaceEmoji(element) {
        if (!element) return;
        var content = element.innerHTML;
        var replaced = content.replace(/\[:([a-zA-Z0-9_\-@]+):\]/g, function (match, name) {
            return has(name)
                ? '<img src="' + src(name) + '" alt="' + name + '" class="emoji-inline">'
                : match;
        }).replace(/\[:sticker:([0-9a-f]{32}):(jpe?g|png|gif|webp):\]/gi, function (match, id, ext) {
            if (!window.CommentStickerPicker) return match;
            var url = window.CommentStickerPicker.stickerUrlFromToken(id, ext);
            return '<img src="' + url + '" alt="表情包" class="comment-sticker-inline">';
        });
        // 没有可换的就不写回：写回 innerHTML 会重建整段节点，评论里已经加载好的照片也会跟着重新解码
        if (replaced !== content) {
            element.innerHTML = replaced;
        }
        // Trim layout-only edges without rebuilding loaded media or changing
        // deliberate line breaks inside the message (or whitespace in code).
        function emptyEdge(node) {
            if (node.nodeType === 3) return !node.nodeValue.trim();
            if (node.nodeType !== 1) return false;
            return node.tagName === 'BR' || /^(DIV|P|SPAN)$/.test(node.tagName)
                && Array.prototype.every.call(node.childNodes, emptyEdge);
        }
        while (element.firstChild && emptyEdge(element.firstChild)) element.firstChild.remove();
        while (element.lastChild && emptyEdge(element.lastChild)) element.lastChild.remove();
        Array.prototype.forEach.call(element.querySelectorAll('span'), function (note) {
            if (note.textContent.replace(/\s+/g, '') !== '以上回复由AI自动生成' || note.querySelector('img')) return;
            note.classList.add('comment-ai-note');
            while (note.previousSibling && emptyEdge(note.previousSibling)) note.previousSibling.remove();
        });
        if (element.querySelector('img')) layoutAttachments(element);
        var captionedPhoto = false;
        var singlePhoto = element.querySelectorAll('.comment-photos img').length === 1;
        if (singlePhoto) {
            var textNodes = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
            for (var textNode = textNodes.nextNode(); textNode; textNode = textNodes.nextNode()) {
                if (/[^\s\u200b\ufeff]/.test(textNode.data)
                    && !textNode.parentElement.closest('.comment-ai-note, .comment-attachment-group')) {
                    captionedPhoto = true;
                    break;
                }
            }
        }
        element.classList.toggle('comment-captioned-photo', captionedPhoto);
        element.classList.toggle('comment-photo-only',
            singlePhoto && !captionedPhoto && element.querySelectorAll('img').length === 1);
        Array.prototype.forEach.call(element.children, function (child) {
            child.classList.remove('comment-edge-first', 'comment-edge-last');
        });
        if (element.firstChild && element.firstChild.nodeType === 1) element.firstChild.classList.add('comment-edge-first');
        if (element.lastChild && element.lastChild.nodeType === 1) element.lastChild.classList.add('comment-edge-last');
        // Pure emoji bubbles have no text baseline. Keep their whole group centered;
        // mixed text, photos, links and stickers retain normal inline layout.
        var emojiCount = 0;
        function onlyEmoji(node) {
            if (node.nodeType === 3) return !node.nodeValue.replace(/[\s\u200b\ufeff]/g, '');
            if (node.nodeType === 8) return true;
            if (node.nodeType !== 1) return false;
            if (node.tagName === 'BR') return true;
            if (node.tagName === 'IMG') {
                var filename;
                try { filename = decodeURIComponent(new URL(node.src, document.baseURI).pathname).match(/\/img\/emoji\/([^/]+)\.png$/); }
                catch (ignore) { return false; }
                if (!filename || !has(filename[1])) return false;
                emojiCount++;
                return true;
            }
            if (!/^(DIV|P|SPAN)$/.test(node.tagName)) return false;
            return Array.prototype.every.call(node.childNodes, onlyEmoji);
        }
        var pure = Array.prototype.every.call(element.childNodes, onlyEmoji) && emojiCount > 0;
        element.classList.toggle('comment-emoji-only', pure);
        function onlyMedia(node) {
            if (node.nodeType === 3) return !node.nodeValue.replace(/[\s\u200b\ufeff]/g, '');
            if (node.nodeType === 8) return true;
            if (node.nodeType !== 1) return false;
            if (node.tagName === 'IMG' || node.tagName === 'BR') return true;
            return /^(DIV|P|SPAN)$/.test(node.tagName) && Array.prototype.every.call(node.childNodes, onlyMedia);
        }
        element.classList.toggle('comment-media-only', element.querySelectorAll('img').length > 0
            && Array.prototype.every.call(element.childNodes, onlyMedia));
        align(element);
    }

    window.CommentEmojiCatalog = {names: names, pathPrefix: pathPrefix, src: src, has: has, align: align};
    window.parseAndReplaceEmoji = parseAndReplaceEmoji;
    document.addEventListener('keydown', function (event) {
        if ((event.key === 'Enter' || event.key === ' ') && !event.repeat
            && event.target.matches('.comment-attachment img[role="button"]')) {
            event.preventDefault();
            event.target.click();
        }
    });

    function parseExistingComments() {
        Array.prototype.forEach.call(document.querySelectorAll('.comment-content'), parseAndReplaceEmoji);
        Array.prototype.forEach.call(document.querySelectorAll('.comment-input-div, #reply-editable'), align);
    }

    var refreshPending = false;
    function refreshAlignment() {
        if (refreshPending) return;
        refreshPending = true;
        window.requestAnimationFrame(function () {
            refreshPending = false;
            Array.prototype.forEach.call(document.querySelectorAll('.comment-content, .comment-input-div, #reply-editable'), align);
        });
    }
    window.addEventListener('resize', refreshAlignment);
    if (document.fonts) {
        document.fonts.ready.then(refreshAlignment);
        if (document.fonts.addEventListener) document.fonts.addEventListener('loadingdone', function () {
            textMidpoints = Object.create(null);
            refreshAlignment();
        });
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', parseExistingComments);
    } else {
        parseExistingComments();
    }
})(window, document);
