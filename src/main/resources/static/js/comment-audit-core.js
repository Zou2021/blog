/*
 * 文章页与留言页共用的评论审核 / 提示 / 定位逻辑。
 *
 * 抽取前这些函数在 post.html 与 links.html 里各有一份完全相同的副本，
 * 改一处必须记得改另一处。这里只收纳两边"逐字节相同且都处于顶层作用域"的函数，
 * 以及差异仅为文案或接口参数、可用配置消除的函数。
 *
 * 两页在措辞（评论 / 留言）、评论片段接口和刷新后的附加动作上本就不同，
 * 通过 window.BlogCommentConfig 传入，行为与抽取前保持一致：
 *
 *   window.BlogCommentConfig = {
 *       noun: '评论',                        // 提示语中的名词
 *       fragmentUrl: '/comments/fragment',   // 评论片段接口
 *       includeBlogId: true,                 // 请求是否携带 blogId
 *       afterRender: function (container, threadId, locateId) {},  // 片段插入后、隐藏提示条前
 *       beforeLocate: function (container, threadId, locateId) {}   // 隐藏提示条后、定位前
 *   };
 *
 * 仍留在各自页面里的是真正分叉的实现（reply、syncReplyContent、insertReplyNode、
 * pollCommentStatus 等），它们在两页的行为本就不同，不做合并。
 */
(function () {
    'use strict';

    if (window.jQuery) {
        window.jQuery.ajaxPrefilter(function (options, originalOptions, xhr) {
            const token = document.querySelector('meta[name="comment-csrf"]');
            const aiToken = document.querySelector('meta[name="ai-page-token"]');
            if (!options.crossDomain && !/^(GET|HEAD|OPTIONS)$/i.test(options.type || 'GET') && aiToken && aiToken.content) {
                xhr.setRequestHeader('X-AI-PAGE-TOKEN', aiToken.content);
            }
            if (!options.crossDomain && !/^(GET|HEAD|OPTIONS)$/i.test(options.type || 'GET')
                && token && token.content) {
                xhr.setRequestHeader('X-CSRF-TOKEN', token.content);
            }
        });
    }

    function cfg() {
        return window.BlogCommentConfig || {};
    }

    function noun() {
        return cfg().noun || '评论';
    }

    function escapeCommentHtml(value) {
        return String(value == null ? '' : value)
            .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

    function closeAuditModal() {
    const modal = document.getElementById('audit-result-modal');
    modal.classList.remove('show');
        }
    function ensureThreadRepliesVisible(threadId, targetCommentId) {
        const threadElement = threadId && String(threadId) !== String(targetCommentId)
            ? document.getElementById('comment-' + threadId) : null;
        if (!threadElement) {
            return waitForCommentElement(targetCommentId, scrollToCommentElement);
        }

        const expandLink = threadElement.querySelector('.show-replies');
        return window.openCommentReplies(threadId, expandLink).then(function (container) {
            if (!container.isConnected) return;
            const reply = document.getElementById('comment-' + targetCommentId);
            if (reply && container.contains(reply)) scrollToCommentElement(reply);
            else showErrorToast(noun() + '已刷新，暂时找不到这条回复');
        }, function () {
            if (threadElement.isConnected) {
                showErrorToast(noun() + '已刷新，回复加载失败，请手动展开重试');
            }
        });
    }
    function hideAiAuditToast() {
    const toast = document.getElementById('ai-audit-toast');
    toast.classList.remove('show');
        }
    function scrollToCommentElement(element) {
    if (!element) return;

    if (window.CommentSubmitNavigation) {
        window.CommentSubmitNavigation.locate(element);
        return;
    }

    element.scrollIntoView({behavior: 'smooth', block: 'center'});
    if (window.CommentLocatePulse) {
        window.CommentLocatePulse.show(element);
    }
        }
    function showAiAuditToast() {
    const toast = document.getElementById('ai-audit-toast');
    updateAuditToastText('AI审核中');

    // 根据当前样式类显示对应的动画
    const animationType = toast.classList.contains('style-tech') ? 'tech' :
        toast.classList.contains('style-minimal') ? 'minimal' :
            toast.classList.contains('style-particle') ? 'particle' : 'tech';

    // 隐藏所有动画
    document.querySelector('.tech-animation').style.display = 'none';
    document.querySelector('.minimal-animation').style.display = 'none';
    document.querySelector('.particle-dots').style.display = 'none';

    // 显示对应动画
    if (animationType === 'tech') {
        document.querySelector('.tech-animation').style.display = 'flex';
    } else if (animationType === 'minimal') {
        document.querySelector('.minimal-animation').style.display = 'flex';
    } else if (animationType === 'particle') {
        document.querySelector('.particle-dots').style.display = 'flex';
    }

    toast.classList.add('show');
        }
    function showAuditModal(type, title, message) {
    const modal = document.getElementById('audit-result-modal');
    const icon = document.getElementById('modal-icon');
    const titleEl = document.getElementById('modal-title');
    const messageEl = document.getElementById('modal-message');

    if (type === 'reject') {
        modal.classList.add('reject-modal');
        icon.textContent = '✕';
        icon.classList.add('reject');
    } else {
        modal.classList.remove('reject-modal');
        icon.textContent = '✓';
        icon.classList.remove('reject');
    }

    titleEl.textContent = title;
    messageEl.textContent = message;
    modal.classList.add('show');
        }
    function updateAuditToastText(text) {
    const toastTitle = document.querySelector('.ai-audit-toast .toast-title');
    if (toastTitle) {
        toastTitle.textContent = text;
    }
        }
    // 两页原本只差调用顺序，效果相同，统一为一种写法。
    function setCommentButtonReady() {
        $('#comment-btn').prop('disabled', false).text('发布');
    }

    // 两页原本只差提示语里的「评论 / 留言」。
    function waitForCommentElement(commentId, callback) {
        const onFound = typeof callback === 'function' ? callback : scrollToCommentElement;
        function onTimeout() {
            if (typeof showErrorToast === 'function') {
                showErrorToast(noun() + '已刷新，但定位失败，请手动展开查看');
            }
        }
        if (window.CommentSubmitNavigation) {
            return window.CommentSubmitNavigation.waitForComment(commentId, onFound, {
                onTimeout: onTimeout
            });
        }
        let attempts = 0;
        function resolve() {
            const element = document.getElementById('comment-' + commentId);
            if (element) {
                onFound(element);
            } else if (++attempts >= 20) {
                onTimeout();
            } else {
                setTimeout(resolve, 150);
            }
        }
        resolve();
    }

    // 两页的差异是：接口地址、是否携带 blogId、提示语名词，以及刷新成功后的附加动作。
    // 全部由 BlogCommentConfig 提供，逻辑主体只保留一份。
    function refreshCommentsAndLocate(detail, targetCommentId) {
        const options = cfg();
        const locateId = targetCommentId || (detail && detail.id);
        const threadId = detail && detail.threadId ? detail.threadId : null;
        if (!locateId) return;

        const data = { commentId: locateId, size: 10 };
        if (options.includeBlogId) {
            const blogId = detail && detail.blogId ? detail.blogId : $("input[name='blogid']").val();
            if (!blogId) return;
            data.blogId = blogId;
        }

        updateAuditToastText('正在刷新' + noun());

        $.ajax({
            type: 'GET',
            url: options.fragmentUrl || '/comments/fragment',
            data: data,
            success: function (html) {
                const container = document.getElementById('comment-container');
                $('#comment-container').html(html);
                $('#comment-container').find('.comment-content').each(function () {
                    parseAndReplaceEmoji(this);
                });
                // 两个钩子点的位置刻意与抽取前一致：留言页原本在隐藏提示条之前刷新
                // 折叠态与弹幕墙，在其之后才让回复缓存失效，顺序不变。
                if (typeof options.afterRender === 'function') {
                    options.afterRender(container, threadId, locateId);
                }
                hideAiAuditToast();
                if (typeof options.beforeLocate === 'function') {
                    options.beforeLocate(container, threadId, locateId);
                }
                ensureThreadRepliesVisible(threadId, locateId);
                setCommentButtonReady();
            },
            error: function () {
                hideAiAuditToast();
                showAuditModal('success', '审核通过',
                    noun() + '已通过审核，但页面刷新失败，请稍后手动刷新查看');
                setCommentButtonReady();
            }
        });
    }


    // 页面中原有调用点全部按全局函数使用，这里保持同样的契约。
    window.closeAuditModal = closeAuditModal;
    window.escapeCommentHtml = escapeCommentHtml;
    window.ensureThreadRepliesVisible = ensureThreadRepliesVisible;
    window.hideAiAuditToast = hideAiAuditToast;
    window.scrollToCommentElement = scrollToCommentElement;
    window.showAiAuditToast = showAiAuditToast;
    window.showAuditModal = showAuditModal;
    window.updateAuditToastText = updateAuditToastText;
    window.setCommentButtonReady = setCommentButtonReady;
    window.waitForCommentElement = waitForCommentElement;
    window.refreshCommentsAndLocate = refreshCommentsAndLocate;
})();
