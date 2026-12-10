/* 楼中楼回复：点「展开 N 条回复」加载、收起 / 再展开（全局 loadReplies，模板里 onclick 调用）。
   原来文章页 pinghsu-post-8.js、留言板 pinghsu-links-8.js 各一份，2026-10-08 合并成这一份，取留言板那份：
   有缓存、加载中重复点不会重复请求、按钮上的箭头图标不丢、回复里的「回复」按钮带图标、头像缺失有默认图。
   window.BlogCommentConfig.replyItem 可以给 AJAX 渲染出来的回复加页面自己的内联样式（旧主题两页的评论样式不同）：
     { textStyle: '…', contentStyle: '…' }
   评论提交成功、列表刷新后由 BlogCommentConfig.beforeLocate 调 window.invalidateCommentReplyCache(楼主 id) 让缓存失效。 */
(function (window, $) {
    'use strict';

    var DEFAULT_AVATAR = '/images/avatar-default.svg';
    var replyCache = new Map();
    var replyInflight = new Map();
    var pendingRender = new WeakMap();

    function cfg() {
        return window.BlogCommentConfig || {};
    }

    function cacheKey(commentId) {
        return String(commentId);
    }

    function invalidateReplyCache(commentId) {
        if (!commentId) return;
        var key = cacheKey(commentId);
        replyCache.delete(key);
        replyInflight.delete(key);
    }

    function requestReplies(commentId) {
        var key = cacheKey(commentId);
        if (replyCache.has(key)) {
            return Promise.resolve(replyCache.get(key));
        }
        if (replyInflight.has(key)) {
            return replyInflight.get(key);
        }
        var request = Promise.resolve($.ajax({
            url: '/comments/replies/tree',
            type: 'GET',
            dataType: 'json',
            timeout: 30000,
            data: {parentId: commentId}
        })).then(function (replies) {
            if (!Array.isArray(replies)) throw new Error('Invalid replies response');
            if (replies.length && replyInflight.get(key) === request) replyCache.set(key, replies);
            return replies;
        });
        replyInflight.set(key, request);
        function clearRequest() {
            if (replyInflight.get(key) === request) replyInflight.delete(key);
        }
        request.then(clearRequest, clearRequest);
        return request;
    }

    function expandedButtonHtml() {
        return '收起回复 <i class="fas fa-chevron-up"></i>';
    }

    function collapsedButtonHtml(replyCount) {
        return '展开' + replyCount + '条回复 <i class="fas fa-chevron-down"></i>';
    }

    // Keep the visible disclosure in place while its thread changes height. Capture at
    // render time so a reader who scrolls during the request keeps their new position.
    function keepDisclosurePosition(button, update) {
        var target = button[0];
        var rect = target && target.getBoundingClientRect();
        if (!rect || rect.bottom <= 0 || rect.top >= window.innerHeight) {
            update();
            return;
        }
        var scroller = document.body.scrollTop ? document.body : document.scrollingElement;
        if (!scroller) { update(); return; }
        var previousAnchor = scroller.style.overflowAnchor;
        scroller.style.overflowAnchor = 'none';
        try {
            update();
            var shift = target.getBoundingClientRect().top - rect.top;
            if (Math.abs(shift) >= 1) scroller.scrollBy({top: shift, behavior: 'instant'});
        } finally {
            scroller.style.overflowAnchor = previousAnchor;
        }
    }

    function showRepliesContainer(container, button) {
        container.addClass('show');
        button.html(expandedButtonHtml()).prop('disabled', false);
        container.find('.comment').css({opacity: '1', transform: 'translateX(0)'});
    }

    function afterRepliesRendered(container) {
        container.find('.comment-content').each(function () {
            window.parseAndReplaceEmoji(this);
        });
        if (window.refreshCommentContentToggles) {
            window.refreshCommentContentToggles(container[0]);
        }
    }

    // 分享链接、审核定位和手动展开共用一次请求，等渲染结束后再查找目标。
    function openReplies(commentId, element) {
        var node = document.getElementById('replies-' + commentId);
        if (!node) return Promise.reject(new Error('Replies container not found'));
        if (pendingRender.has(node)) return pendingRender.get(node);

        var container = $(node);
        var button = $(element).find('button');
        if (container.children('.comment').length) {
            keepDisclosurePosition(button, function () { showRepliesContainer(container, button); });
            return Promise.resolve(node);
        }
        var originalHtml = button.html();
        button.html('加载中...').prop('disabled', true);
        container.attr('aria-busy', 'true');

        function finish() {
            pendingRender.delete(node);
            container.removeAttr('aria-busy');
        }
        function resetButton() {
            container.removeClass('show');
            if (button.length) button.html(originalHtml).prop('disabled', false);
        }
        var pending = requestReplies(commentId)
            .then(function (replies) {
                keepDisclosurePosition(button, function () {
                    renderReplyTree(container, replies);
                    afterRepliesRendered(container);
                    if (replies.length) showRepliesContainer(container, button);
                    else resetButton();
                });
                finish();
                return node;
            })
            .catch(function (error) {
                container.empty();
                resetButton();
                finish();
                throw error;
            });
        pendingRender.set(node, pending);
        return pending;
    }

    function loadReplies(element) {
        var trigger = $(element);
        var commentId = trigger.data('commentid');
        var node = document.getElementById('replies-' + commentId);
        if (!node || pendingRender.has(node)) return;
        var container = $(node);
        if (container.hasClass('show') && container.children('.comment').length) {
            var button = trigger.find('button');
            keepDisclosurePosition(button, function () {
                container.removeClass('show');
                button.html(collapsedButtonHtml(trigger.data('replycount')));
                container.find('.comment').css({opacity: '0', transform: 'translateX(-20px)'});
            });
            return;
        }
        return openReplies(commentId, element).catch(function (error) {
            console.error('加载回复失败:', error);
            window.showErrorToast('回复加载失败，请重新展开重试');
        });
    }

    // 平铺所有回复（包括嵌套的子回复），一次性插入
    function renderReplyTree(container, replies) {
        if (!replies || replies.length === 0) {
            container.empty();
            return;
        }
        var template = document.createElement('template');
        template.innerHTML = flattenReplies(replies).map(function(reply){return renderReplyItem(reply, Number(container[0].id.replace("replies-", "")));}).join('');
        container.empty();
        container[0].appendChild(template.content);
    }

    function flattenReplies(replies) {
        var flat = [];
        (replies || []).forEach(function (reply) {
            flat.push(reply);
            if (reply.replyComments && reply.replyComments.length > 0) {
                flat = flat.concat(flattenReplies(reply.replyComments));
            }
        });
        return flat;
    }

    function styleAttr(style) {
        return style ? ' style="' + style + '"' : '';
    }

    function renderReplyItem(reply, threadId) {
        var esc = window.escapeCommentHtml;
        var itemCfg = cfg().replyItem || {};
        var avatar = reply.avatarThumb || reply.avatar || DEFAULT_AVATAR;
        // 内容在服务端已经转义过，只把换行换成 <br>
        var content = reply.content ? String(reply.content).trim().replace(/\n/g, '<br>') : '';
        return ''
            + '<div class="comment" id="comment-' + reply.id + '" style="margin-top: 15px; margin-bottom: 15px;">'
            + '<a class="avatar"><img src="' + esc(avatar) + '" loading="lazy" decoding="async" alt=""></a>'
            + '<div class="content"><div class="cmt-heading"><div class="cmt-heading-info">'
            + '<a class="author"><span>' + esc(reply.nickname) + '</span></a>'
            + '<span> @ </span>'
            + '<a class="author" style="color: var(--air-primary)"><span>' + esc(reply.parentName) + '</span></a>'
            + '<div class="metadata">'
            + '<span class="date">' + formatDate(reply.createTime) + '</span>'
            + '<span class="cmt-province" style="color: var(--air-muted)">' + esc(reply.province) + '</span>'
            + '</div>'
            + '</div>'
            + (window.CommentLinkShare ? window.CommentLinkShare.buttonHtml(reply.id, threadId) : '')
            + '</div>'
            + '<div class="text"' + styleAttr(itemCfg.textStyle) + '>'
            + '<div class="comment-content"' + styleAttr(itemCfg.contentStyle) + '>' + content + '</div>'
            + '</div>'
            + '<div class="actions">'
            + '<a class="reply" data-commentid="' + reply.id + '" data-commentnickname="' + esc(reply.nickname) + '" onclick="reply(this)">'
            + '<button class="mini ui teal basic circular button"><i class="fas fa-reply"></i> 回复</button>'
            + '</a>'
            + '</div>'
            + '</div>'
            + '</div>';
    }

    function padZero(num) {
        return String(num).padStart(2, '0');
    }

    function formatDate(dateString) {
        if (!dateString) return '';
        var date = new Date(dateString);
        return date.getFullYear() + '-' + padZero(date.getMonth() + 1) + '-' + padZero(date.getDate())
            + ' ' + padZero(date.getHours()) + ':' + padZero(date.getMinutes()) + ':' + padZero(date.getSeconds());
    }

    window.loadReplies = loadReplies;
    window.openCommentReplies = openReplies;
    window.invalidateCommentReplyCache = invalidateReplyCache;
})(window, jQuery);
