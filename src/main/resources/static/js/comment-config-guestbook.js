/* 留言板配置（留言逻辑在 /js/comment-core.js、comment-replies.js、comment-audit-core.js，2026-10-08 合并两页后只剩配置）
   以及留言板自己的表情样式。必须在 comment-core.js 之前加载。 */
    window.BlogCommentConfig = {
        noun: '留言',
        fragmentUrl: '/comments/links/fragment',
        includeBlogId: false,
        requireQq: true,
        linkifyBareUrl: false,
        replyEditor: {min: 160},
        replyItem: {
            textStyle: 'font-size: 20px;',
            contentStyle: 'white-space: pre-wrap; word-wrap: break-word; overflow-wrap: break-word;'
        },
        afterRender: function (container) {
            if (window.refreshCommentContentToggles) {
                window.refreshCommentContentToggles(container);
            }
            if (window.refreshMessageDanmakuWall) {
                window.refreshMessageDanmakuWall({force: true});
            }
        },
        // 提交成功后刷新留言列表：这一楼的回复缓存要作废，否则展开看到的还是旧的
        beforeLocate: function (container, threadId, locateId) {
            window.invalidateCommentReplyCache(threadId || locateId);
        }
    };

    (function () {
        // 表情悬停效果、正文里的表情统一 32px（留言板一直是这个尺寸）
        var style = document.createElement('style');
        style.innerHTML = `
            .emoji-item:hover {
                transform: scale(1.15) !important;
                background: #e9f2ff !important;
                box-shadow: 0 0 0 2px rgba(37, 117, 252, 0.3) !important;
                z-index: 10;
            }
            .emoji-inline {
                width: 32px;
                height: 32px;
                vertical-align: middle;
                display: inline-block;
                margin: 0 2px;
            }
        `;
        document.head.appendChild(style);
    })();
