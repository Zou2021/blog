/* 评论 / 留言的提交与回复：QQ 自动填头像和昵称、回复弹窗（全局 reply，模板里 onclick 调用）、
   主输入框发布、提交后轮询 AI 审核状态。
   原来文章页 pinghsu-post-3.js 和留言板 pinghsu-links-4.js + pinghsu-links-5.js 各写一份，2026-10-08 合并成这一份（以文章页为底）。
   两页不同的地方都在 window.BlogCommentConfig 里（页面配置脚本先于本文件加载）：
     noun            '评论' / '留言'，用在提示文字里
     requireQq       发布时 QQ 是否必填（留言板必填）
     linkifyBareUrl  整条内容只是一个网址时包成链接（文章页的老行为）
     replyEditor     回复框高度 {min, max}；有 max 时随内容在 min~max 之间长高，没有就固定最小高度
   以及 comment-audit-core.js 用的 fragmentUrl / includeBlogId / afterRender / beforeLocate。
   合并时顺手修掉的问题：
     - 文章页打开过回复弹窗再发顶层评论，parentName 会带上刚才回复的人（旧的全局 replyName 没清）
     - 邮箱一律在提交时按 QQ 现算（文章页原来读 QQ 框失焦时写进隐藏 email 框的值，没失焦就提交会是空的）
     - 留言板回复弹窗开着时再点「回复」：箭头函数里的 closeReplyModal 还没定义就被调用（ReferenceError）
     - 留言板关弹窗时 $(document).off('click') / $(window).off('resize') 没带命名空间，把页面上别的点击、缩放监听一起解绑了
     - 文章页校验失败用 alert，改成和留言板一样的轻提示 */
(function (window, $) {
    'use strict';

    const IDENTITY_KEY = 'blog-comment-identity';

    function cfg() {
        return window.BlogCommentConfig || {};
    }

    function noun() {
        return cfg().noun || '评论';
    }

    function replyEditor() {
        var size = cfg().replyEditor || {};
        return {min: size.min || 160, max: size.max || 0};
    }

    function replyEditorSizeStyle() {
        var size = replyEditor();
        return 'min-height: ' + size.min + 'px;' + (size.max ? ' max-height: ' + size.max + 'px;' : '');
    }

    function normalizeQq(value) {
        return String(value || '').trim().replace(/@qq\.com$/i, '');
    }

    function validQq(qq) {
        return /^[0-9]{5,11}$/.test(qq);
    }

    function qqEmail(qq) {
        return qq ? qq + '@qq.com' : '';
    }

    function qqAvatar(qq) {
        return `https://q1.qlogo.cn/g?b=qq&nk=${qq}&s=100`;
    }

    function readIdentity() {
        try {
            return JSON.parse(window.localStorage.getItem(IDENTITY_KEY));
        } catch (_) {
            return null;
        }
    }

    function validAvatar(data) {
        return typeof data === 'string' && data.length <= 175000
            && /^data:image\/(?:jpeg|png|gif|webp);base64,[A-Za-z0-9+/]+={0,2}$/.test(data);
    }

    function restoreIdentity($qq, $nickname) {
        if ($qq.val() || $nickname.val()) return '';
        const saved = readIdentity();
        if (!saved) return '';
        const qq = typeof saved.qq === 'string' && validQq(saved.qq) ? saved.qq : '';
        const nickname = typeof saved.nickname === 'string' ? saved.nickname : '';
        $qq.val(qq)[0].dispatchEvent(new Event('input', {bubbles: true}));
        $nickname.val(nickname)[0].dispatchEvent(new Event('input', {bubbles: true}));
        return qq && saved.automatic === true ? nickname : '';
    }

    // 校验失败（400）时服务端会带一句原因；拿不到就用通用说法，不把整段错误页 / JSON 原样弹出来
    function submitErrorMessage(xhr) {
        var json = xhr && xhr.responseJSON;
        var message = json && (json.message || json.msg);
        return message && typeof message === 'string' && message.length <= 60
            ? '提交失败：' + message
            : '提交失败，请稍后重试';
    }

    function showErrorToast(message) {
        window.showErrorToast(message);
    }

    function bindQqNickname($qq, $nickname, $avatar, $email) {
        const defaultAvatar = $avatar.attr('src');
        $avatar.data('defaultCommentAvatar', defaultAvatar);
        const placeholder = $nickname.attr('placeholder') || '昵称';
        let autoNickname = restoreIdentity($qq, $nickname);
        let qq = normalizeQq($qq.val());
        let timer;
        let request;
        let avatarQq = '';
        let avatarRequest;
        let manualEdit = Boolean($nickname.val().trim()) && !autoNickname;
        let writingNickname = false;

        function rememberIdentity(fromLookup) {
            const savedQq = validQq(qq) ? qq : '';
            const nickname = $nickname.val().trim();
            try {
                const storage = window.localStorage;
                const current = readIdentity();
                if (fromLookup && (!current || current.qq !== savedQq || current.nickname)) return;
                if (!savedQq && !nickname) {
                    storage.removeItem(IDENTITY_KEY);
                    return;
                }
                const identity = {
                    qq: savedQq, nickname: nickname,
                    automatic: Boolean(savedQq && nickname && nickname === autoNickname)
                };
                if (current && current.qq === savedQq && validAvatar(current.avatar)) identity.avatar = current.avatar;
                storage.setItem(IDENTITY_KEY, JSON.stringify(identity));
            } catch (_) {
                // Browsers that block local storage can still use the forms normally.
            }
        }

        function rememberAvatar(requestedQq, data) {
            const current = readIdentity();
            if (!current || current.qq !== requestedQq) return;
            try {
                if (data) current.avatar = data;
                else delete current.avatar;
                window.localStorage.setItem(IDENTITY_KEY, JSON.stringify(current));
            } catch (_) {
                // The image can still be displayed when browser storage is blocked.
            }
        }

        function cancelAvatar() {
            const previous = avatarRequest;
            avatarRequest = null;
            avatarQq = '';
            $avatar.off('.commentAvatar');
            if (previous) previous.abort();
        }

        function showLocalAvatar(requestedQq, data, remember) {
            $avatar.off('.commentAvatar').one('error.commentAvatar', function () {
                $avatar.off('.commentAvatar');
                rememberAvatar(requestedQq, '');
                $avatar.attr('src', qqAvatar(requestedQq));
            });
            if (remember) {
                $avatar.one('load.commentAvatar', () => rememberAvatar(requestedQq, data));
            }
            $avatar.attr('src', data);
        }

        function showAvatar() {
            if (!validQq(qq) || avatarQq === qq) return;
            const requestedQq = qq;
            avatarQq = requestedQq;
            const saved = readIdentity();
            if (saved && saved.qq === requestedQq && validAvatar(saved.avatar)) {
                showLocalAvatar(requestedQq, saved.avatar, false);
                return;
            }

            const pending = $.ajax({type: 'POST', url: '/api/comments/qq-avatar',
                data: {qq: requestedQq}, dataType: 'json', timeout: 4500});
            avatarRequest = pending;
            function applyAvatar(result) {
                if (avatarRequest !== pending || qq !== requestedQq) return;
                if (result && validAvatar(result.avatar)) showLocalAvatar(requestedQq, result.avatar, true);
                else $avatar.attr('src', qqAvatar(requestedQq));
            }
            pending.done(applyAvatar).fail(() => applyAvatar(null)).always(function () {
                if (avatarRequest === pending) avatarRequest = null;
            });
        }

        function loading(active) {
            $nickname.toggleClass('loading', active).attr('aria-busy', String(active));
            $avatar.toggleClass('loading', active);
        }

        function cancelLookup() {
            clearTimeout(timer);
            if (request) {
                const previous = request;
                request = null;
                previous.abort();
                loading(false);
            }
        }

        function writeNickname(nickname) {
            autoNickname = nickname;
            writingNickname = true;
            $nickname.val(nickname);
            $nickname[0].dispatchEvent(new Event('input', {bubbles: true}));
            writingNickname = false;
        }

        function lookup() {
            showAvatar();
            if (request || manualEdit || $nickname.val().trim()) return;

            const requestedQq = qq;
            loading(true);
            const pending = $.ajax({
                url: '/api/comments/qq-nickname',
                type: 'POST',
                data: {qq: requestedQq},
                dataType: 'json',
                timeout: 4500
            });
            request = pending;
            const stillCurrent = () => request === pending && normalizeQq($qq.val()) === requestedQq;
            pending.done(function (result) {
                if (!stillCurrent() || manualEdit || $nickname.val().trim()) return;
                if (result && typeof result.nickname === 'string' && result.nickname.trim()) {
                    $nickname.attr('placeholder', placeholder);
                    writeNickname(result.nickname);
                    rememberIdentity(true);
                } else {
                    $nickname.attr('placeholder', '请手动填写昵称');
                }
            }).fail(function () {
                if (stillCurrent() && !manualEdit) $nickname.attr('placeholder', '请手动填写昵称');
            }).always(function () {
                if (request === pending) {
                    request = null;
                    loading(false);
                }
            });
        }

        function schedule(immediate) {
            const next = normalizeQq($qq.val());
            if (next !== qq) {
                cancelLookup();
                cancelAvatar();
                qq = next;
                if (autoNickname && $nickname.val() === autoNickname) writeNickname('');
                autoNickname = '';
                manualEdit = Boolean($nickname.val().trim());
                $nickname.attr('placeholder', placeholder);
                if (defaultAvatar) $avatar.attr('src', defaultAvatar);
            }
            clearTimeout(timer);
            const valid = validQq(qq);
            if ($email) $email.val(valid ? qqEmail(qq) : '');
            if (!valid) return;
            if (immediate) lookup();
            else timer = setTimeout(lookup, 650);
        }

        if ($email) $email.val(validQq(qq) ? qqEmail(qq) : '');
        $qq.on('input.commentQq', function () {
            schedule(false);
            rememberIdentity();
        })
            .on('blur.commentQq', () => schedule(true));
        $nickname.on('input.commentQq', function () {
            if (writingNickname) return;
            manualEdit = true;
            autoNickname = '';
            cancelLookup();
            rememberIdentity();
            showAvatar();
        });
        showAvatar();
        return function () {
            $qq.off('.commentQq');
            $nickname.off('.commentQq');
            cancelLookup();
            cancelAvatar();
        };
    }

    // ========== 回复弹窗 ==========
    var replyModal = null;
    var replyStickerPicker = null;
    var replyModalScrollLock = null;
    var replyModalPagePosition = null;
    var replyReturnFocus = null;
    var replyModalClosing = false;
    var pendingReplyTarget = null;
    var stopReplyQqLookup = null;

    function reply(obj) {
        // 键盘回车/空格触发的 click，detail 是 0：这种情况打开后把焦点放进输入框，鼠标、触屏点开的不动（免得手机弹出键盘）
        const replyEvent = window.event;
        const openedByKeyboard = !!(replyEvent && replyEvent.type === 'click' && replyEvent.detail === 0);
        if (replyModalClosing) {
            pendingReplyTarget = obj;
            return;
        }
        // 如果已有模态窗口则用动画移除
        if (replyModal) {
            pendingReplyTarget = obj;
            closeReplyModal(function () {
                const target = pendingReplyTarget;
                pendingReplyTarget = null;
                if (target) reply(target);
            });
            return;
        }

        // 确保从 data 属性获取值
        const commentId = $(obj).data('commentid');
        const commentNickname = $(obj).data('commentnickname');

        if (!commentId || !commentNickname) {
            console.error("无法获取评论ID或昵称");
            return;
        }

        const avatarSrc = $(obj).closest('.comment').find('.avatar img').attr('src');

        // 创建表情面板HTML (38x38尺寸)
        const emojiItemHtml = file => `
            <div class="emoji-item" style="width: 38px; height: 38px; margin: 4px 3px; padding: 2px; cursor: pointer; display: inline-flex;
                    border-radius: 4px; justify-content: center; align-items: center;
                    transition: all 0.2s ease; box-sizing: border-box;">
                <img src="${emojiPathPrefix}${file}.png"
                    alt="${file}" loading="lazy"
                    style="width: 34px; height: 34px; object-fit: contain;">
            </div>
        `;
        const emojiFileNames = window.CommentEmojiCatalog.names;
        const emojiPathPrefix = window.CommentEmojiCatalog.pathPrefix;
        const emojiGridHtml = emojiFileNames.map(emojiItemHtml).join('');
        // 「最近用过」排在最前（回复弹窗每次打开都重建，所以这里拼一次就是最新的）
        const recentEmojiHtml = window.CommentEmojiRecent
            ? window.CommentEmojiRecent.markup(emojiFileNames, emojiItemHtml)
            : '';

        // 获取当前博客信息
        const blogid = $("input[name='blogid']").val();
        const blogUrl = $("input[name='blogUrl']").val();

        // 创建模态窗口
        replyModal = $(`
    <div class="reply-modal" id="reply-modal" style="position: fixed; top: 0; left: 0; width: 100%; height: 100%; background: rgba(0,0,0,0.5); display: flex; justify-content: center; align-items: center; z-index: 9999; opacity: 0; transform: translateY(-20px);">
        <div class="modal-content" style="background: white; border-radius: 12px; box-shadow: 0 10px 30px rgba(0,0,0,0.2); width: 90%; max-width: 500px; transform: translateY(-50px); opacity: 0;">
            <div style="padding: 18px 20px; border-bottom: 1px solid #f0f0f0; display: flex; align-items: center; gap: 10px; position: relative;">
                <img src="${escapeCommentHtml(avatarSrc)}" class="ui mini circular image" style="width: 36px; height: 36px;">
                <span>回复 @ <a class="author" style="color: var(--air-primary)"><span>${escapeCommentHtml(commentNickname)}</span></a></span>
                <button class="close-btn" type="button" aria-label="关闭" style="position: absolute; top: 18px; right: 20px; background: none; border: none; font-size: 18px; cursor: pointer;">×</button>
            </div>
            <div style="padding: 20px;">
                <form id="reply-form" class="ui form">
                    <input type="hidden" name="blogid" value="${blogid}"/>
                    <input type="hidden" name="blogUrl" value="${escapeCommentHtml(blogUrl)}"/>
                    <input type="hidden" name="parentId" value="${commentId}">
                    <input type="hidden" name="parentName" value="${escapeCommentHtml(commentNickname)}">
                    <input type="hidden" name="parentCommentId" value="${commentId}">
                    <div class="field">
                        <textarea name="content" id="reply-textarea" style="display:none;"></textarea>
                        <div id="reply-editable" contenteditable="true" role="textbox" aria-multiline="true" aria-label="回复内容" placeholder="写下你的回复..."
                             style="${replyEditorSizeStyle()} font-family: var(--blog-font-sans); font-size: 16px; width: 100%; box-sizing: border-box; border: 1px solid #ddd; border-radius: 4px; padding: 10px; outline: none; overflow-y: auto; white-space: pre-wrap; text-align: left;${replyEditor().max ? ' transition: height 0.2s ease;' : ''}"></div>
                    </div>

                    <div class="field" style="margin-top: -2px; margin-bottom: 12px; position: relative; padding-left: 5px;">
                        <span class="emoji-trigger" role="button" tabindex="0" aria-label="插入表情" style="cursor: pointer; font-size: 22px; width: 32px; height: 32px; display: inline-flex; align-items: center; justify-content: center; border-radius: 4px; transition: all 0.2s ease; background-color: transparent;">
                            <i class="far fa-smile fa-2x" style="color: #2575fc;font-size: 30px;"></i>
                        </span>

                        <div class="emoji-panel" style="display: none; position: absolute; top: 100%; left: 0; margin-top: 8px; background: white; border: 1px solid #e0e0e0; border-radius: 8px; box-shadow: 0 6px 24px rgba(0,0,0,0.12); z-index: 100; width: 380px; max-height: 240px; overflow-y: auto; padding: 12px; -webkit-overflow-scrolling: touch;">
                            <div style="display: flex; flex-wrap: wrap; justify-content: flex-start;">
                                ${recentEmojiHtml}${emojiGridHtml}
                            </div>
                        </div>
                    </div>

                    <div class="fields" style="margin-top: -6px; display: flex; gap: 10px;">
                        <div class="field" style="flex: 1;">
                            <div class="ui left icon input">
                                <i class="fa fa-qq icon"></i>
                                <input type="text" name="qq" placeholder="QQ" class="reply-qq" style="width: 100%;" inputmode="numeric" autocomplete="off">
                                <span class="clear-input" style="display: none;">
                                    <i class="fa fa-times-circle"></i>
                                </span>
                            </div>
                        </div>
                        <div class="field" style="flex: 1;">
                            <div class="ui left icon input">
                                <i class="fa fa-user icon"></i>
                                <input type="text" name="nickname" placeholder="昵称" class="reply-nickname" style="width: 100%;" autocomplete="nickname">
                                <span class="clear-input" style="display: none;">
                                    <i class="fa fa-times-circle"></i>
                                </span>
                            </div>
                        </div>
                    </div>
                </form>
            </div>
            <div style="padding: 15px 20px; border-top: 1px solid #f0f0f0; display: flex; justify-content: flex-end; gap: 10px;">
                <button class="ui button cancel-btn" style="background: #f7f7f7; color: #555; border: 1px solid #e2e8f0;">取消</button>
                <button class="ui violet button submit-btn" style="background: linear-gradient(135deg, #1989fa, #007acc); color: white; border: none;">提交回复</button>
            </div>
        </div>
    </div>
    `);

        // 「回复」是没有 href 的 <a>，本身拿不到焦点，关闭后把焦点还给里面的按钮
        replyReturnFocus = (obj && obj.querySelector && obj.querySelector('button')) || obj;
        replyModalPagePosition = window.PageScrollStability
            ? window.PageScrollStability.capture()
            : {x: window.pageXOffset || 0, y: window.pageYOffset || 0};
        replyModalScrollLock = window.PageScrollStability
            && window.PageScrollStability.isCompactViewport(768)
            ? window.PageScrollStability.acquire('reply-modal')
            : null;

        // 添加到页面
        $('body').append(replyModal);

        // 初始化回复框的清除按钮
        if (typeof initReplyClearButtons === 'function') {
            initReplyClearButtons(replyModal[0]);
        }

        // 显示动画（滑动+淡入）
        setTimeout(() => {
            replyModal.css({
                'opacity': '1',
                'transform': 'translateY(0)',
                'transition': 'opacity 0.3s ease, transform 0.4s ease-out'
            });

            replyModal.find('.modal-content').css({
                'opacity': '1',
                'transform': 'translateY(0)',
                'transition': 'opacity 0.3s ease, transform 0.4s cubic-bezier(0.175, 0.885, 0.32, 1.275)'
            });
        }, 10);

        const $textarea = replyModal.find('#reply-textarea');
        const $editable = replyModal.find('#reply-editable');

        // 设置初始高度（会随内容长高的才需要）
        if (replyEditor().max) {
            $editable.css('height', replyEditor().min + 'px');
        }

        // 键盘打开时焦点进输入框：以前留在页面上的「回复」按钮，Tab 要先走完整页才到弹窗。
        // 鼠标、触屏点开的不动焦点（免得手机弹键盘、按钮上冒焦点框）
        if (openedByKeyboard) {
            if (window.PageScrollStability) {
                window.PageScrollStability.focusWithoutScrolling($editable[0], window.PageScrollStability.capture());
            } else {
                $editable[0].focus({preventScroll: true});
            }
        }

        // Esc：表情面板开着先收面板，否则关弹窗（表情包面板自己在捕获阶段处理 Esc 并阻止传播）
        $(document).on('keydown.replyModal', function (e) {
            if (e.key !== 'Escape' || !replyModal) return;
            const $openPanel = replyModal.find('.emoji-panel:visible');
            if ($openPanel.length) {
                $openPanel.hide();
                replyModal.find('.emoji-trigger').trigger('focus');
                return;
            }
            closeReplyModal();
        });

        // 同步内容函数
        const adjustReplyEditableHeight = replyEditor().max
            ? window.CommentEditable.autoHeight($editable[0], replyEditor().min, replyEditor().max)
            : function () {};

        function syncReplyContent() {
            $textarea.val(window.CommentEditable.serialize($editable[0]));
            adjustReplyEditableHeight();
        }

        $editable.on('input', syncReplyContent);
        replyStickerPicker = window.CommentStickerPicker
            && typeof window.CommentStickerPicker.attach === 'function'
            ? window.CommentStickerPicker.attach({
                editor: $editable[0],
                textarea: $textarea[0],
                anchor: replyModal.find('.emoji-trigger')[0],
                onChange: syncReplyContent
            })
            : null;

        // 添加emoji表情功能
        // 表情按钮点击事件
        replyModal.find('.emoji-trigger').on('keydown', function (e) {
            if (e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                $(this).trigger('click');
            }
        });
        replyModal.find('.emoji-trigger').click(function (e) {
            e.stopPropagation();
            const $panel = $(this).siblings('.emoji-panel');
            $panel.toggle();

            // 位置调整
            positionEmojiPanel();

            // 同步当前可视窗口的尺寸
            updateReplyViewport();
        });

        // 表情选择事件
        replyModal.find('.emoji-item').on('mousedown', function (e) {
            e.preventDefault(); // 防止失去焦点
        }).on('click', function () {
            const emojiImg = $(this).find('img');
            const emojiName = emojiImg.attr('alt') || '';
            if (window.CommentEmojiRecent) window.CommentEmojiRecent.remember(emojiName);

            window.CommentEditable.insertAtCaret($editable[0], window.CommentEditable.emojiImage(emojiName));
            syncReplyContent();
        });

        // 修复移动端滚动问题
        replyModal.find('.emoji-panel').on('touchmove', function (e) {
            // 允许在表情面板上滚动
            e.stopPropagation();
        });

        // 点击其他地方关闭表情面板
        $(document).on('click.replyModal', function (e) {
            // 点右上角 × 时弹窗已在本次点击里关闭（replyModal 置空），冒泡上来要跳过
            if (!replyModal) {
                return;
            }
            if (!$(e.target).closest('.emoji-panel').length &&
                !$(e.target).hasClass('emoji-trigger') &&
                !$(e.target).closest('.emoji-item').length) {
                replyModal.find('.emoji-panel').hide();
            }
        });

        // 调整表情面板位置函数 - 确保始终在按钮下方
        function positionEmojiPanel() {
            if (!replyModal) return;
            const $panel = replyModal.find('.emoji-panel');
            if ($panel.css('display') === 'none') return;
            if ($panel.css('position') === 'static') return;

            // 确保在表情按钮正下方
            $panel.css({
                'top': '100%',
                'bottom': 'auto',
                'margin-top': '8px',
                'margin-bottom': '0'
            });

            // 获取按钮位置
            const $trigger = replyModal.find('.emoji-trigger');
            const triggerOffset = $trigger.offset();
            const panelWidth = $panel.outerWidth();

            // 右侧空间检测
            const rightSpace = $(window).width() - triggerOffset.left;

            if (rightSpace < panelWidth) {
                // 右侧空间不足，左移
                $panel.css({
                    'left': 'auto',
                    'right': '0'
                });
            } else {
                // 正常位置
                $panel.css({
                    'left': '0',
                    'right': 'auto'
                });
            }
        }

        // Size from the actual window, including a keyboard-reduced visual viewport.
        // CSS controls panel height and column count; device detection cannot do that.
        function updateReplyViewport() {
            if (!replyModal) return;
            if (window.CommentEmojiCatalog.align) window.CommentEmojiCatalog.align($editable[0]);
            const viewport = window.visualViewport;
            replyModal[0].style.setProperty('--reply-viewport-height', (viewport ? viewport.height : window.innerHeight) + 'px');
            replyModal[0].style.setProperty('--reply-viewport-top', (viewport ? viewport.offsetTop : 0) + 'px');
            const panel = replyModal.find('.emoji-panel')[0];
            if (panel && $(panel).is(':visible')) {
                const body = replyModal.find('.modal-content > :nth-child(2)')[0];
                const form = replyModal.find('#reply-form')[0];
                const style = window.getComputedStyle(body);
                const shell = window.getComputedStyle(replyModal[0]);
                const card = replyModal.find('.modal-content')[0];
                const cardStyle = window.getComputedStyle(card);
                const chromeHeight = card.firstElementChild.getBoundingClientRect().height + card.lastElementChild.getBoundingClientRect().height;
                const bodyLimit = (viewport ? viewport.height : window.innerHeight) - parseFloat(shell.paddingTop) - parseFloat(shell.paddingBottom)
                    - chromeHeight - parseFloat(cardStyle.borderTopWidth) - parseFloat(cardStyle.borderBottomWidth);
                const fixedContent = form.getBoundingClientRect().height - panel.getBoundingClientRect().height;
                const available = bodyLimit - parseFloat(style.paddingTop) - parseFloat(style.paddingBottom) - fixedContent - 2;
                replyModal[0].style.setProperty('--reply-panel-max-height', Math.floor(Math.max(96, Math.min(280, available))) + 'px');
            }
        }

        // 监听窗口大小变化，调整面板位置
        $(window).on('resize.replyModal', function () {
            positionEmojiPanel();
            updateReplyViewport();
        });
        if (window.visualViewport) $(window.visualViewport).on('resize.replyModal scroll.replyModal', updateReplyViewport);
        updateReplyViewport();

        // 关闭模态框的函数
        const closeThisModal = (callback) => {
            closeReplyModal(callback);
        };

        // 使用事件委托绑定事件
        replyModal.on('click', '.cancel-btn, .close-btn', () => closeThisModal());

        // 添加防抖逻辑防止用户重复提交
        let isSubmitting = false;
        replyModal.on('click', '.submit-btn', function () {
            const $submitBtn = $(this);
            const originalText = $submitBtn.text();

            const qq = normalizeQq(replyModal.find('.reply-qq').val());
            const nickname = replyModal.find('.reply-nickname').val().trim();
            const content = replyModal.find('textarea[name="content"]').val().trim();

            if (!content) {
                showErrorToast('回复内容不能为空');
                return;
            }
            if (!qq) {
                showErrorToast('请填写QQ号');
                return;
            }
            if (!nickname) {
                showErrorToast('请填写昵称');
                return;
            }

            if (isSubmitting) return; // 防止重复提交

            isSubmitting = true;
            // 更新按钮状态
            $submitBtn.text('提交中...')
                .css({
                    'opacity': '0.8',
                    'transform': 'scale(0.98)',
                    'transition': 'all 0.2s ease'
                });

            const email = qqEmail(qq);
            const avatar = qqAvatar(qq);

            const data = {
                blogid: blogid,
                blogUrl: blogUrl,
                content: content,
                nickname: nickname,
                qq: qq,
                email: email,
                avatar: avatar,
                parentId: commentId,
                parentName: commentNickname,
                parentCommentId: commentId
            };

            $.ajax({
                type: "POST",
                url: '/comments',
                data: $.param(data),
                contentType: 'application/x-www-form-urlencoded; charset=UTF-8',
                success: function (response) {
                    closeThisModal();

                    // 显示AI审核中提示
                    showAiAuditToast();

                    // 开始轮询审核状态
                    if (response && response.commentId) {
                        pollCommentStatus(response.commentId, response.imageRequested === true ? 150 : (response.extendedAiWait === true ? 90 : 30));
                    } else {
                        // 如果没有获取到commentId，显示简化提示
                        setTimeout(function () {
                            hideAiAuditToast();
                            showAuditModal('success', '提交成功', '您的回复已提交，正在审核中，请稍后刷新页面查看');
                        }, 3000);
                    }
                },
                error: function (xhr) {
                    // 错误时重置按钮
                    $submitBtn.text(originalText).prop('disabled', false)
                        .css({
                            'opacity': '1',
                            'transform': 'scale(1)'
                        });
                    showErrorToast(submitErrorMessage(xhr));
                    isSubmitting = false;
                }
            });
        });

        stopReplyQqLookup = bindQqNickname(replyModal.find('.reply-qq'),
            replyModal.find('.reply-nickname'), replyModal.find('.ui.mini.circular.image'));
    }

    function closeReplyModal(callback) {
        if (!replyModal) return;
        const modalToClose = replyModal;
        const stickerPickerToDestroy = replyStickerPicker;
        const scrollLockToRelease = replyModalScrollLock;
        const pagePositionToRestore = replyModalPagePosition;
        const returnFocus = replyReturnFocus;
        replyModalClosing = true;
        replyModal = null;
        replyStickerPicker = null;
        replyModalScrollLock = null;
        replyModalPagePosition = null;
        replyReturnFocus = null;
        if (stopReplyQqLookup) stopReplyQqLookup();
        stopReplyQqLookup = null;

        if (document.activeElement
            && modalToClose[0].contains(document.activeElement)
            && typeof document.activeElement.blur === 'function') {
            document.activeElement.blur();
        }
        if (stickerPickerToDestroy
            && typeof stickerPickerToDestroy.destroy === 'function') {
            stickerPickerToDestroy.destroy();
        }

        modalToClose.css({
            'opacity': '0',
            'transform': 'translateY(-20px)',
            'transition': 'opacity 0.3s ease, transform 0.3s ease'
        });

        modalToClose.find('.modal-content').css({
            'opacity': '0',
            'transform': 'translateY(-50px)',
            'transition': 'opacity 0.2s ease, transform 0.3s ease'
        });

        setTimeout(() => {
            modalToClose.remove();
            $(document).off('click.replyModal');
            $(document).off('keydown.replyModal');
            $(window).off('resize.replyModal');
            if (window.visualViewport) $(window.visualViewport).off('.replyModal');
            let stablePosition = pagePositionToRestore;
            if (window.PageScrollStability && scrollLockToRelease) {
                stablePosition = window.PageScrollStability.release(
                    scrollLockToRelease) || stablePosition;
            } else if (window.PageScrollStability && stablePosition) {
                window.PageScrollStability.restore(stablePosition);
            }
            if (window.PageScrollStability && returnFocus && returnFocus.isConnected) {
                window.PageScrollStability.focusWithoutScrolling(
                    returnFocus,
                    stablePosition);
            }
            replyModalClosing = false;
            if (callback) {
                callback();
            } else if (pendingReplyTarget) {
                const target = pendingReplyTarget;
                pendingReplyTarget = null;
                reply(target);
            }
        }, 300);
    }

    // ========== 提交后轮询审核状态，完成后无刷新定位到评论 / AI 回复 ==========
    let commentAiPolling;
    function statusPolling() {
        if (commentAiPolling) return commentAiPolling;
        let storage;
        try { storage = window.localStorage; } catch (_) { storage = null; }
        commentAiPolling = window.CommentAiPolling.create({
            page: window.location.pathname === '/about' ? '/links' : window.location.pathname,
            storage: storage,
            request: function (id, success, error, complete) {
                return $.ajax({type: 'GET', url: '/api/comments/detail/' + id, dataType: 'json',
                    timeout: 10000, success: success, error: error, complete: complete});
            },
            onWaiting: function (response) {
                const status = Number(response.status);
                updateAuditToastText(status === 2 ? 'AI回复中' : status === 1 || status === 7 ? '等待AI回复，后台会自动重试' : '后台审核中');
            },
            onBackground: function () {
                hideAiAuditToast();
                setCommentButtonReady();
                showAuditModal('success', '后台继续处理', noun() + '已保存，AI仍在后台审核或生成回复。关闭页面不会中断，完成后会自动更新，也可稍后重新打开本页查看。');
            },
            onComplete: function (response) {
                refreshCommentsAndLocate(response, response.aiReply && response.aiReply.id ? response.aiReply.id : response.id);
            },
            onFailure: function (response) {
                hideAiAuditToast();
                if (Number(response.status) === 4) {
                    showAuditModal('reject', '审核未通过', '您的' + noun() + '未通过审核\n原因：' + (response.rejectReason || '内容不符合社区规范'));
                } else {
                    if (Number(response.status) === 5) refreshCommentsAndLocate(response, response.id);
                    showAuditModal('reject', 'AI服务暂不可用', Number(response.status) === 5
                        ? '您的' + noun() + '已发布，AI回复暂未完成，请稍后查看。' : '当前AI服务暂时不可用，请稍后再试。');
                }
                setCommentButtonReady();
            },
            onMissing: function () { hideAiAuditToast(); setCommentButtonReady(); },
            onExpired: function () { hideAiAuditToast(); setCommentButtonReady(); }
        });
        return commentAiPolling;
    }
    function pollCommentStatus(commentId, maxAttempts) {
        return statusPolling().start(commentId, maxAttempts || 30, false);
    }
    // Only public task IDs and timestamps are remembered; no content, cookies or credentials.
    statusPolling().restore();

    function clearMainCommentEditor() {
        const editable = document.getElementById('comment-editable');
        const textarea = document.getElementById('aaa');

        if (editable) {
            if (window.CommentPhotoUpload) {
                window.CommentPhotoUpload.clear(editable);
            }
            editable.innerHTML = '';
            editable.dispatchEvent(new Event('input', { bubbles: true }));
        }
        if (textarea) {
            textarea.value = '';
        }
    }

    // ========== 主输入框发布 ==========
    function submitMainComment(e) {
        e.preventDefault();
        var $button = $('#comment-btn');
        var raw = String($('#aaa').val() || '').trim();
        var nickname = String($('#nickname').val() || '').trim();
        var qq = normalizeQq($('#QQ').val());

        if (!raw) {
            showErrorToast(noun() + '内容不能为空');
            return;
        }
        if (cfg().requireQq && !qq) {
            showErrorToast('请填写QQ号');
            return;
        }
        if (!nickname) {
            showErrorToast('请填写昵称');
            return;
        }

        var content = raw;
        if (cfg().linkifyBareUrl && (raw.startsWith('http://') || raw.startsWith('https://'))) {
            content = '<strong><a href =' + raw + ' target=_blank>' + raw + '</a></strong>';
        }

        var data = {
            blogid: String($("input[name='blogid']").val() || '').trim(),
            blogUrl: String($("input[name='blogUrl']").val() || '').trim(),
            content: content,
            nickname: nickname,
            qq: String($('#QQ').val() || '').trim(),
            email: qqEmail(qq),
            avatar: validQq(qq) ? qqAvatar(qq) : $('#avatar').data('defaultCommentAvatar'),
            parentId: -1,
            parentName: '',
            parentCommentId: -1
        };

        $button.prop('disabled', true).text('提交中...');
        $.ajax({
            type: 'POST',
            url: '/comments',
            data: $.param(data),
            dataType: 'json',
            contentType: 'application/x-www-form-urlencoded; charset=UTF-8',
            success: function (response) {
                // 同时清空可见编辑器及用于提交的隐藏字段
                clearMainCommentEditor();
                showAiAuditToast();
                if (response && response.commentId) {
                    pollCommentStatus(response.commentId, response.imageRequested === true ? 150 : (response.extendedAiWait === true ? 90 : 30));
                } else {
                    setTimeout(function () {
                        hideAiAuditToast();
                        showAuditModal('success', '提交成功', '您的' + noun() + '已提交，正在审核中，请稍后刷新页面查看');
                        $button.prop('disabled', false).text('发布');
                    }, 3000);
                }
            },
            error: function (xhr) {
                $button.prop('disabled', false).text('发布');
                showErrorToast(submitErrorMessage(xhr));
            }
        });
    }

    $(function () {
        if ($('#QQ').length) {
            bindQqNickname($('#QQ'), $('#nickname'), $('#avatar'), $('#ccc'));
        }
        $('#comment-btn').off('click.blogComment').on('click.blogComment', submitMainComment);
    });

    window.reply = reply;
})(window, jQuery);
