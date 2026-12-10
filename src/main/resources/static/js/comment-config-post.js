/* 文章页评论配置（评论逻辑在 /js/comment-core.js、comment-replies.js、comment-audit-core.js，2026-10-08 合并两页后只剩配置）
   必须在 comment-core.js 之前加载。 */
    window.BlogCommentConfig = {
        noun: '评论',
        fragmentUrl: '/comments/fragment',
        includeBlogId: true,
        requireQq: false,
        linkifyBareUrl: true,
        replyEditor: {min: 200, max: 300},
        // 旧主题文章页评论的「便签纸」样式，AJAX 加载的回复也套上，和服务端渲染的保持一致
        replyItem: {
            contentStyle: 'white-space: pre-wrap; background:#fafafa repeating-linear-gradient(-45deg,#fff,#fff 1.125rem,transparent 1.125rem,transparent 2.25rem);box-shadow:0 2px 5px rgba(0,0,0,.15);margin:20px 0;padding:15px;border-radius:5px;font-size:16px;color:#555; text-align: left;'
        },
        // 提交成功后刷新评论列表：这一楼的回复缓存要作废，否则展开看到的还是旧的
        beforeLocate: function (container, threadId, locateId) {
            window.invalidateCommentReplyCache(threadId || locateId);
        }
    };
