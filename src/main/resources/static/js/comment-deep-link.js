/* 评论 / 留言深链定位：?commentId=…&threadId=… 打开页面后滚到那条评论（回复先展开它所在的楼）。
   原 pinghsu-post-11.js（文章页）与 pinghsu-links-12.js（留言板）两份拷贝，2026-10-08 合并：
   文章页要等 Mermaid / 代码块折叠做完再定位；留言板图片多，定位后图片撑开布局会把目标推走，要复查。两边现在都做。
   <script data-missing-toast="true">：找不到评论时提示（文章页）。留言板分页，评论不在当前页很正常，不提示。 */
(function () {
    var script = document.currentScript;
    var toastWhenMissing = !!(script && script.dataset.missingToast === 'true');

    function initDeepLink() {
        var urlParams = new URLSearchParams(window.location.search);
        var targetCommentId = urlParams.get('commentId');
        var threadId = urlParams.get('threadId');
        if (!targetCommentId) return;

        function toast(message) {
            if (typeof showErrorToast === 'function') {
                showErrorToast(message);
            }
        }

        function locateNow(element) {
            // 与弹幕定位、AI 审核后定位共用一套：平滑滚动 + 顶栏偏移 + 停稳后校正
            if (window.CommentSubmitNavigation
                && typeof window.CommentSubmitNavigation.locate === 'function') {
                window.CommentSubmitNavigation.locate(element);
            } else {
                element.scrollIntoView({behavior: 'smooth', block: 'start'});
            }
        }

        // Mermaid 出图、代码块美化（长代码折叠）做完之前正文高度还会变，先滚过去的话
        // 评论会被推走、还得再挪一次。等它们做完（最多 4 秒）再定位，一次落到位。留言板没有正文，直接定位。
        function whenArticleSettled(callback) {
            var settled = window.articleContentSettled;
            var done = false;
            var run = function () {
                if (!done) {
                    done = true;
                    callback();
                }
            };
            if (!settled || typeof settled.then !== 'function') {
                run();
                return;
            }
            settled.then(run, run);
            setTimeout(run, 4000);
        }

        // 楼中楼展开后图片陆续加载会把布局往下推，目标会漂走。8 秒内每 500ms 复查一次，
        // 用户一旦自己滚动就立刻停手，不跟用户抢滚动条。
        function watchDrift(element) {
            var checkCount = 0;
            var userTookOver = false;
            var events = ['wheel', 'touchstart', 'keydown'];
            var yieldToUser = function () {
                userTookOver = true;
            };
            events.forEach(function (evt) {
                window.addEventListener(evt, yieldToUser, {passive: true, once: true});
            });
            var timer = setInterval(function () {
                checkCount++;
                if (userTookOver || checkCount > 16 || !element.isConnected) {
                    clearInterval(timer);
                    events.forEach(function (evt) {
                        window.removeEventListener(evt, yieldToUser);
                    });
                    return;
                }
                // 判「漂了」以「该停在哪」为基准：目标是垂直居中的，不能拿固定的视口比例判断
                var rect = element.getBoundingClientRect();
                var nav = window.CommentSubmitNavigation;
                var headerBottom = nav ? nav.getHeaderOffset() : 0;
                var wanted = nav && nav.desiredViewportTop ? nav.desiredViewportTop(element) : headerBottom;
                if (rect.top < headerBottom - 4 || Math.abs(rect.top - wanted) > window.innerHeight * 0.25) {
                    locateNow(element);
                }
            }, 500);
        }

        // 深链只负责定位，不改变评论原有背景或边框
        function locateElement(element) {
            whenArticleSettled(function () {
                locateNow(element);
                // 展开回复或图片撑开布局后可能漂移，稳定后补一次提示
                setTimeout(function () {
                    if (window.CommentLocatePulse) {
                        window.CommentLocatePulse.showOnce(element, 'deep-link:' + targetCommentId);
                    }
                }, 500);
                watchDrift(element);
            });
        }

        var targetElement = document.getElementById('comment-' + targetCommentId);
        if (targetElement && !targetElement.closest('.replies-container')) {
            locateElement(targetElement);
            return;
        }
        if (!threadId || threadId === targetCommentId) {
            if (targetElement) locateElement(targetElement);
            else if (toastWhenMissing) toast('无法找到指定评论');
            return;
        }
        var threadElement = document.getElementById('comment-' + threadId);
        if (!threadElement) {
            if (targetElement) locateElement(targetElement);
            else if (toastWhenMissing) toast('无法找到这条回复所在的评论');
            return;
        }

        var expandLink = threadElement.querySelector('.show-replies');
        function locateParent(message) {
            if (!threadElement.isConnected) return;
            whenArticleSettled(function () {
                if (!threadElement.isConnected) return;
                locateNow(threadElement);
                toast(message);
            });
        }
        // 以回复列表的实际结果为准。加载期间保留按钮的加载状态，成功后直接定位回复。
        window.openCommentReplies(threadId, expandLink).then(function (container) {
            if (!container.isConnected) return;
            var reply = document.getElementById('comment-' + targetCommentId);
            if (reply && container.contains(reply)) locateElement(reply);
            else locateParent('这条回复暂不可见，已定位到原' + ((window.BlogCommentConfig || {}).noun || '评论'));
        }, function () {
            locateParent(expandLink ? '回复加载失败，可点击展开重试' : '回复加载失败，请刷新页面重试');
        });
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initDeepLink);
    } else {
        initDeepLink();
    }
})();
