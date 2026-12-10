/* 文章助手（AI 对话）：围绕本文提问、流式逐字输出、暂停 / 继续 / 重新生成、历史记录。
   （2026-10-09 前叫 extracted/pinghsu-post-13.js，从云笺模板的内联脚本抽出来的） */
(function () {
        'use strict';

        // 消息下面的操作按钮：复制、重新生成、继续生成（原来同样的 HTML 在七处各拼一遍）
        var COPY_BUTTON = '<button class="ai-chat-action-btn" title="复制内容" onclick="copyMessageContent(this)"><i class="far fa-clone"></i></button>';
        var REGENERATE_BUTTON = '<button class="ai-chat-action-btn" title="重新生成" onclick="regenerateMessage(this)"><i class="fas fa-rotate-right"></i></button>';
        var RESUME_BUTTON = '<button class="ai-chat-resume-text-btn" onclick="resumeFromMessage(this)">继续生成</button>';

        // 获取文章信息
        var articleId = window.BLOG_POST_ARTICLE_ID;
        // DOM元素
        var widget = document.getElementById('aiChatWidget');
        var toggleBtn = document.getElementById('aiChatToggle');
        var chatWindow = document.getElementById('aiChatWindow');
        var closeBtn = document.getElementById('aiChatCloseBtn');
        var clearBtn = document.getElementById('aiChatClearBtn');
        var messagesContainer = document.getElementById('aiChatMessages');
        var input = document.getElementById('aiChatInput');
        // 只有带鼠标键盘的电脑才提示「Enter 发送」：手机键盘上的回车不一定在，写了反而误导（10-08）
        if (input && window.matchMedia && window.matchMedia('(hover: hover) and (pointer: fine)').matches) {
            input.setAttribute('placeholder', '输入问题，Enter 发送');
        }
        var sendBtn = document.getElementById('aiChatSendBtn');
        var welcomeDiv = document.getElementById('aiChatWelcome');
        var badge = document.getElementById('aiChatBadge');
        var scrollToTopBtn = document.getElementById('scroll-to-top-btn');
        var resizeHandle = document.getElementById('aiChatResizeHandle');
        var scrollBottomBtn = document.getElementById('aiChatScrollBottom');

        // 状态
        var isOpen = false;
        var isLoading = false;
        var messages = [];
        var chatPageScrollLock = null;
        var chatPagePosition = null;
        var storageKey = 'ai_chat_history_' + (articleId || 'global');
        var pendingKey = storageKey + '_pending';
        var activeTaskId = null;
        var pollTimer = null;

        function forgetTask(id) {
            clearTimeout(pollTimer);
            pollTimer = null;
            try {
                var saved = JSON.parse(localStorage.getItem(pendingKey) || 'null');
                if (saved && saved.requestId === id) localStorage.removeItem(pendingKey);
            } catch (ignored) {}
            activeTaskId = null;
        }

        // 窗口尺寸调整状态
        var isResizing = false;
        var resizeStartX, resizeStartY;
        var resizeStartWidth, resizeStartHeight;

        // AI生成状态管理: 'idle' | 'thinking' | 'generating' | 'paused' | 'completed'
        var aiGenerationState = 'idle';
        var typingController = null;
        var currentAIMessageDiv = null;
        var currentMessageContent = '';
        var resumeCallback = null;
        var pendingResponse = null; // 用于存储思考中被暂停时的响应数据
        var hasNewConversationStarted = false; // 标记是否已开始新对话，用于控制继续生成按钮的显示

        // 停掉正在进行（或暂停中）的逐字输出
        function stopTyping() {
            if (!typingController) return;
            typingController.stopped = true;
            if (typingController.timeoutId) {
                clearTimeout(typingController.timeoutId);
            }
        }

        // 初始化
        function init() {
            bindEvents();
            updateInputState();
            restoreWindowSize();
            // marked.min.js 是 defer 加载的，本脚本执行时它还没到；这时渲染历史消息，
            // markdownToHtml 只能退回纯文本，刷新后 AI 回复的格式就全丢了。
            // defer 脚本在 DOMContentLoaded 之前一定执行完，所以等到那时再渲染。
            if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', loadChatHistory, {once: true});
                document.addEventListener('DOMContentLoaded', restorePendingTask, {once: true});
            } else {
                loadChatHistory();
                restorePendingTask();
            }
        }

        // 绑定事件
        function bindEvents() {
            // 打开/关闭对话窗口
            toggleBtn.addEventListener('click', toggleChat);
            closeBtn.addEventListener('click', closeChat);

            // 清空对话
            clearBtn.addEventListener('click', clearChat);

            // 发送消息
            sendBtn.addEventListener('click', sendMessage);
            input.addEventListener('keydown', function (e) {
                if (e.key === 'Enter' && !e.shiftKey) {
                    e.preventDefault();
                    sendMessage();
                }
            });

            // 输入框自动调整高度
            input.addEventListener('input', function () {
                updateInputState();
                autoResizeInput();
            });

            // 快捷问题
            document.querySelectorAll('.ai-chat-quick-btn').forEach(function (btn) {
                btn.addEventListener('click', function () {
                    var question = this.getAttribute('data-question');
                    if (question) {
                        input.value = question;
                        sendMessage();
                    }
                });
            });

            // 窗口尺寸调整功能
            if (resizeHandle) {
                resizeHandle.addEventListener('mousedown', startResize);
            }

            // 点击窗口外部关闭
            document.addEventListener('click', function (e) {
                if (isOpen && !widget.contains(e.target) && !toggleBtn.contains(e.target)) {
                    closeChat();
                }
            });

            document.addEventListener('keydown', function (e) {
                if (e.key === 'Escape' && isOpen) {
                    closeChat();
                }
            });

            // 阻止窗口内部点击冒泡
            chatWindow.addEventListener('click', function (e) {
                e.stopPropagation();
            });

            // 消息区域滚动检测 - 控制滚动到底部按钮的显示/隐藏
            if (messagesContainer && scrollBottomBtn) {
                messagesContainer.addEventListener('scroll', function () {
                    var scrollTop = messagesContainer.scrollTop;
                    var scrollHeight = messagesContainer.scrollHeight;
                    var clientHeight = messagesContainer.clientHeight;
                    var scrollBottom = scrollHeight - scrollTop - clientHeight;

                    // 当滚动位置距离底部超过100px时显示按钮
                    if (scrollBottom > 100) {
                        scrollBottomBtn.classList.add('visible');
                    } else {
                        scrollBottomBtn.classList.remove('visible');
                    }
                });

                // 点击滚动到底部按钮
                scrollBottomBtn.addEventListener('click', function () {
                    scrollToBottom();
                    // 添加点击反馈动画
                    scrollBottomBtn.style.transform = 'translateX(-50%) scale(0.9)';
                    setTimeout(function () {
                        scrollBottomBtn.style.transform = '';
                    }, 150);
                });
            }
        }

        // 打开/关闭对话
        function toggleChat() {
            if (isOpen) {
                closeChat();
            } else {
                openChat();
            }
        }

        // 打开对话
        function openChat() {
            chatPagePosition = window.PageScrollStability
                ? window.PageScrollStability.capture()
                : {x: window.pageXOffset || 0, y: window.pageYOffset || 0};
            if (window.PageScrollStability
                && window.PageScrollStability.isCompactViewport(767)
                && !chatPageScrollLock) {
                chatPageScrollLock = window.PageScrollStability.acquire(
                    'article-ai-chat');
            }
            isOpen = true;
            chatWindow.classList.add('active');
            chatWindow.setAttribute('aria-hidden', 'false');
            toggleBtn.setAttribute('aria-expanded', 'true');
            document.body.classList.add('ai-chat-open');
            badge.style.display = 'none';
            badge.textContent = '0';

            // 隐藏机器人按钮
            if (toggleBtn) {
                toggleBtn.style.display = 'none';
            }

            // 返回顶部按钮在对话框开着时不让键盘走到（显隐由 back-to-top.js 按页面上开着的弹层统一处理）
            if (scrollToTopBtn) {
                scrollToTopBtn.setAttribute('aria-hidden', 'true');
                scrollToTopBtn.setAttribute('tabindex', '-1');
            }

            scrollToBottom();
            setTimeout(function () {
                if (!isOpen || !chatWindow.classList.contains('active')) {
                    return;
                }
                if (window.PageScrollStability) {
                    window.PageScrollStability.focusWithoutScrolling(
                        input,
                        chatPagePosition);
                } else {
                    input.focus();
                }
            }, 100);
        }

        // 关闭对话
        function closeChat() {
            if (document.activeElement === input
                && typeof input.blur === 'function') {
                input.blur();
            }
            isOpen = false;
            chatWindow.classList.remove('active');
            chatWindow.setAttribute('aria-hidden', 'true');
            toggleBtn.setAttribute('aria-expanded', 'false');
            document.body.classList.remove('ai-chat-open');

            // 显示机器人按钮
            if (toggleBtn) {
                toggleBtn.style.display = 'flex';
            }

            if (scrollToTopBtn) {
                scrollToTopBtn.removeAttribute('aria-hidden');
                scrollToTopBtn.setAttribute('tabindex', '0');
            }

            // 隐藏滚动到底部按钮
            if (scrollBottomBtn) {
                scrollBottomBtn.classList.remove('visible');
            }
            var stablePosition = chatPagePosition;
            if (window.PageScrollStability && chatPageScrollLock) {
                stablePosition = window.PageScrollStability.release(
                    chatPageScrollLock) || stablePosition;
            } else if (window.PageScrollStability && stablePosition) {
                window.PageScrollStability.restore(stablePosition);
            }
            chatPageScrollLock = null;
            chatPagePosition = null;
            if (window.PageScrollStability && toggleBtn) {
                window.PageScrollStability.focusWithoutScrolling(
                    toggleBtn,
                    stablePosition);
            }
        }

        // 开始调整窗口尺寸
        function startResize(e) {
            if (!isOpen) return;

            isResizing = true;
            resizeStartX = e.clientX;
            resizeStartY = e.clientY;
            resizeStartWidth = chatWindow.offsetWidth;
            resizeStartHeight = chatWindow.offsetHeight;

            // 添加调整状态样式
            chatWindow.classList.add('resizing');
            resizeHandle.classList.add('resizing');

            // 绑定全局鼠标事件
            document.addEventListener('mousemove', handleResize);
            document.addEventListener('mouseup', stopResize);

            // 阻止默认行为
            e.preventDefault();
            e.stopPropagation();
        }

        // 处理窗口尺寸调整
        var resizeTicking = false;
        var pendingResizeX = 0;
        var pendingResizeY = 0;

        function applyPendingResize() {
            resizeTicking = false;
            if (!isResizing) return;

            // 计算新的尺寸（从右下角向左上角调整）
            var deltaX = resizeStartX - pendingResizeX;
            var deltaY = resizeStartY - pendingResizeY;

            var newWidth = resizeStartWidth + deltaX;
            var newHeight = resizeStartHeight + deltaY;

            // 应用尺寸限制
            var minWidth = 320;
            var minHeight = 400;
            var maxWidth = Math.min(window.innerWidth - 40, 560);
            var maxHeight = Math.min(window.innerHeight - 100, 680);

            newWidth = Math.max(minWidth, Math.min(newWidth, maxWidth));
            newHeight = Math.max(minHeight, Math.min(newHeight, maxHeight));

            // 应用新尺寸
            chatWindow.style.width = newWidth + 'px';
            chatWindow.style.height = newHeight + 'px';
        }

        // mousemove 的派发频率高于刷新率（高回报率鼠标一帧内能来好几个），
        // 每个事件都写 width/height 等于一帧内反复作废布局，这里合并到每帧一次。
        function handleResize(e) {
            if (!isResizing) return;
            pendingResizeX = e.clientX;
            pendingResizeY = e.clientY;
            // 阻止默认行为
            e.preventDefault();
            if (resizeTicking) return;
            resizeTicking = true;
            window.requestAnimationFrame(applyPendingResize);
        }

        // 停止调整窗口尺寸
        function stopResize() {
            isResizing = false;

            // 移除调整状态样式
            chatWindow.classList.remove('resizing');
            resizeHandle.classList.remove('resizing');

            // 移除全局鼠标事件
            document.removeEventListener('mousemove', handleResize);
            document.removeEventListener('mouseup', stopResize);

            // 保存窗口尺寸到本地存储
            var currentWidth = chatWindow.offsetWidth;
            var currentHeight = chatWindow.offsetHeight;
            try {
                localStorage.setItem('ai_chat_window_width', currentWidth);
                localStorage.setItem('ai_chat_window_height', currentHeight);
            } catch (e) {
                // 忽略存储错误
            }
        }

        // 恢复保存的窗口尺寸
        function restoreWindowSize() {
            try {
                var savedWidth = localStorage.getItem('ai_chat_window_width');
                var savedHeight = localStorage.getItem('ai_chat_window_height');

                if (savedWidth && savedHeight) {
                    var width = parseInt(savedWidth, 10);
                    var height = parseInt(savedHeight, 10);

                    // 验证尺寸是否在有效范围内
                    var minWidth = 320;
                    var minHeight = 400;
                    var maxWidth = Math.min(window.innerWidth - 40, 560);
                    var maxHeight = Math.min(window.innerHeight - 100, 680);

                    if (width >= minWidth && width <= maxWidth &&
                        height >= minHeight && height <= maxHeight) {
                        chatWindow.style.width = width + 'px';
                        chatWindow.style.height = height + 'px';
                    }
                }
            } catch (e) {
                // 忽略存储错误
            }
        }

        // 清空对话
        function clearChat() {
            if (messages.length === 0) return;

            showConfirmDialog('清空对话', '确定要清空所有对话记录吗？', function () {
                forgetTask(activeTaskId);
                // 停止任何正在进行的生成
                stopTyping();

                // 重置所有状态
                aiGenerationState = 'idle';
                currentAIMessageDiv = null;
                resumeCallback = null;
                pendingResponse = null;
                isLoading = false;
                hasNewConversationStarted = false;

                messages = [];
                saveChatHistory();
                renderMessages();
                welcomeDiv.style.display = 'block';
                updateInputState();
            });
        }

        // 自定义确认对话框
        function showConfirmDialog(title, message, onConfirm) {
            if (document.querySelector('.ai-chat-confirm-overlay')) return;
            var focusedBefore = document.activeElement;
            var scrollLock = window.PageScrollStability
                ? window.PageScrollStability.acquire('ai-chat-confirm') : null;
            var overlay = document.createElement('div');
            overlay.className = 'ai-chat-confirm-overlay';
            overlay.innerHTML = `
                <section class="ai-chat-confirm-dialog" role="dialog" aria-modal="true" aria-labelledby="ai-confirm-title" aria-describedby="ai-confirm-message">
                    <div class="ai-chat-confirm-icon" aria-hidden="true"><i class="fas fa-trash-alt"></i></div>
                    <h3 id="ai-confirm-title">${escapeHtml(title)}</h3>
                    <p id="ai-confirm-message">${escapeHtml(message)}</p>
                    <div class="ai-chat-confirm-actions">
                        <button id="confirm-cancel" type="button">取消</button>
                        <button id="confirm-ok" type="button">清空</button>
                    </div>
                </section>`;
            document.body.appendChild(overlay);
            var cancel = overlay.querySelector('#confirm-cancel');
            var confirm = overlay.querySelector('#confirm-ok');
            function close(accepted) {
                document.removeEventListener('keydown', handleKeys, true);
                overlay.remove();
                if (window.PageScrollStability) {
                    if (scrollLock) window.PageScrollStability.release(scrollLock);
                    window.PageScrollStability.focusWithoutScrolling(focusedBefore);
                } else if (focusedBefore && focusedBefore.isConnected) {
                    focusedBefore.focus({preventScroll: true});
                }
                if (accepted && onConfirm) onConfirm();
            }
            function handleKeys(event) {
                if (event.key === 'Escape') {
                    event.preventDefault(); event.stopImmediatePropagation(); close(false);
                } else if (event.key === 'Tab') {
                    if (event.shiftKey && document.activeElement === cancel) {
                        event.preventDefault(); confirm.focus();
                    } else if (!event.shiftKey && document.activeElement === confirm) {
                        event.preventDefault(); cancel.focus();
                    }
                }
            }
            cancel.addEventListener('click', function (event) { event.stopPropagation(); close(false); });
            confirm.addEventListener('click', function (event) { event.stopPropagation(); close(true); });
            overlay.addEventListener('click', function (event) {
                if (event.target === overlay) { event.stopPropagation(); close(false); }
            });
            document.addEventListener('keydown', handleKeys, true);
            if (window.PageScrollStability) window.PageScrollStability.focusWithoutScrolling(cancel);
            else cancel.focus({preventScroll: true});
        }

        // 发送消息
        function sendMessage() {
            // 如果AI正在生成中，点击发送按钮则暂停生成
            if (aiGenerationState === 'thinking' || aiGenerationState === 'generating') {
                togglePauseResume();
                return;
            }

            // 注意：暂停状态下，发送按钮只用于发送新消息
            // 继续生成只能通过点击"继续生成"按钮

            var question = input.value.trim();
            if (!question || isLoading) return;

            // 如果之前有暂停的生成，先清理状态
            if (aiGenerationState === 'paused') {
                // 如果有待处理的响应，清空它
                if (pendingResponse) {
                    pendingResponse = null;
                }
                // 如果有暂停的typingController，停止它
                stopTyping();
                // 移除之前的loading消息（如果存在）
                if (currentAIMessageDiv && currentAIMessageDiv.id === 'aiChatLoading') {
                    currentAIMessageDiv.remove();
                }
                // 从历史记录中移除暂停状态的消息（避免之后点击继续生成时恢复旧内容）
                var lastMessage = messages[messages.length - 1];
                if (lastMessage && lastMessage.role === 'ai' && lastMessage.paused) {
                    messages.pop();
                    saveChatHistory();
                }
                // 重置状态
                aiGenerationState = 'idle';
                currentAIMessageDiv = null;
                resumeCallback = null;
            }

            // 标记已开始新对话，之后不再显示继续生成按钮
            hasNewConversationStarted = true;

            // 立即移除页面上所有旧的"继续生成"按钮
            var resumeButtons = document.querySelectorAll('.ai-chat-resume-text-btn');
            resumeButtons.forEach(function (btn) {
                btn.remove();
            });

            // 添加用户消息
            addMessage('user', question);
            input.value = '';
            updateInputState();
            autoResizeInput();

            // 显示加载状态
            showLoading();

            // 调用AI接口
            callAIAPI(question);
        }

        // 调用AI接口
        function callAIAPI(question) {
            isLoading = true;
            aiGenerationState = 'thinking';
            updateInputState();

            var requestData = {
                articleId: articleId,
                question: question,
                history: messages.slice(0, -1).slice(-10).map(function (item) {
                    return {role: item.role, content: item.content};
                }),
                requestId: newTaskId()
            };

            try { localStorage.setItem(pendingKey, JSON.stringify(requestData)); } catch (ignored) {}
            activeTaskId = requestData.requestId;
            followTask(requestData, true);
        }

        function submitArticleTask(requestData) {
            return fetch('/api/ai-chat', {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'X-AI-PAGE-TOKEN': document.querySelector('meta[name="ai-page-token"]')?.content || ''
                },
                body: JSON.stringify(requestData)
            })
                .then(function (response) {
                    if (!response.ok) {
                        return response.json().catch(function(){return {};}).then(function(error){return {success: false, status: 'FAILED', message: error.message || '请求未通过验证，请刷新页面后重试。'};});
                    }
                    return response.json();
                })
        }

        function newTaskId() {
            var bytes = new Uint8Array(16);
            window.crypto.getRandomValues(bytes);
            return Array.from(bytes, function (n) { return n.toString(16).padStart(2, '0'); }).join('');
        }

        function taskHeaders() {
            return {'X-AI-PAGE-TOKEN': document.querySelector('meta[name="ai-page-token"]')?.content || ''};
        }

        function followTask(request, submit) {
            var id = request.requestId;
            if (activeTaskId !== id) return;
            var pending = submit ? submitArticleTask(request) :
                fetch('/api/ai-chat/tasks/' + encodeURIComponent(id), {headers: taskHeaders()}).then(function (response) {
                    if (activeTaskId !== id) return null;
                    if (response.status === 404) return submitArticleTask(request);
                    if (response.status === 401 || response.status === 403) {
                        return {status: 'FAILED', success: false, message: '页面凭证已过期，请刷新后重试。'};
                    }
                    if (!response.ok) throw new Error('任务连接暂时中断');
                    return response.json();
                });
            function next(delay) {
                if (activeTaskId === id) pollTimer = setTimeout(function () { followTask(request, false); }, delay);
            }
            pending.then(function (data) {
                if (activeTaskId !== id || !data) return;
                if (data.taskId && data.status !== 'DONE' && data.status !== 'FAILED') {
                    next(2500);
                    return;
                }
                forgetTask(id);
                hideLoading();
                isLoading = false;
                if (aiGenerationState === 'paused') { pendingResponse = data; return; }
                var answered = !!(data.success && data.answer);
                aiGenerationState = answered ? 'generating' : 'completed';
                updateInputState();
                addMessage('ai', answered ? data.answer : (data.message || '上游未完成这次请求，请稍后重试。'), answered);
            }).catch(function () { next(4000); });
        }

        function restorePendingTask() {
            var saved;
            try { saved = JSON.parse(localStorage.getItem(pendingKey) || 'null'); } catch (ignored) {}
            if (!saved || !saved.requestId || activeTaskId) return;
            activeTaskId = saved.requestId;
            isLoading = true;
            aiGenerationState = 'thinking';
            showLoading();
            updateInputState();
            followTask(saved, false);
        }

        // 添加消息
        function addMessage(role, content, enableTyping) {
            var message = {
                id: newTaskId(),
                role: role,
                content: content,
                time: new Date().toISOString()
            };
            messages.push(message);
            saveChatHistory();

            // AI消息启用打字机效果
            if (role === 'ai' && enableTyping) {
                renderMessageWithTyping(message);
            } else {
                renderMessage(message);
            }
            scrollToBottom();

            // 隐藏欢迎消息
            if (welcomeDiv) {
                welcomeDiv.style.display = 'none';
            }

            // 如果是用户消息且对话窗口未打开，更新红点数字
            if (role === 'user' && !isOpen) {
                updateBadgeCount();
            }
        }

        // 更新红点数字（统计用户发起的对话数）
        function updateBadgeCount() {
            // 统计用户消息数量
            var userMessageCount = messages.filter(function (msg) {
                return msg.role === 'user';
            }).length;

            if (userMessageCount > 0) {
                badge.textContent = userMessageCount.toString();
                badge.style.display = 'flex';
            } else {
                badge.style.display = 'none';
            }
        }

        // 配置Marked.js解析器（只配一次：use 会叠加扩展）
        var markedConfigured = false;
        // 中文紧挨的加粗：「而不是**`kill -9`**。」按 CommonMark 的左右侧规则不算加粗，模型又很爱这么写。
        // 行内扩展先于内置规则试，内容照常交给行内解析（行内代码、链接都还在）；*** 开头结尾的交回内置规则
        var cjkStrong = {
            name: 'cjkStrong',
            level: 'inline',
            start: function (src) {
                var i = src.indexOf('**');
                return i < 0 ? undefined : i;
            },
            tokenizer: function (src) {
                var m = /^\*\*(?![\s*])((?:\\[\s\S]|[^\\])*?[^\s*\\])\*\*(?!\*)/.exec(src);
                if (m) {
                    return {type: 'strong', raw: m[0], text: m[1], tokens: this.lexer.inlineTokens(m[1])};
                }
            }
        };

        function configureMarked() {
            if (typeof marked === 'undefined') {
                console.warn('Marked.js not loaded');
                return false;
            }
            if (markedConfigured) {
                return true;
            }

            // 配置marked选项
            marked.setOptions({
                breaks: true,        // 支持GitHub风格的换行
                gfm: true,           // 启用GitHub风格的Markdown
                headerIds: false,    // 不生成标题ID
                mangle: false,       // 不转义内联HTML
                sanitize: false,     // 不进行HTML转义（我们手动处理）
                smartLists: true,    // 智能列表
                smartypants: false,  // 不换智能标点：正文里的 --force 会变成 –force，"key" 变成弯引号
                xhtml: false         // 不强制XHTML
            });
            if (typeof marked.use === 'function') {
                marked.use({extensions: [cjkStrong]});
            }
            markedConfigured = true;
            return true;
        }

        // 表格紧跟在文字行下面时站里这版 marked 不认（要空一行），整张表会变成带竖线的段落；
        // 在表头前补一个空行。代码块里的不动
        var TABLE_DELIMITER = /^ {0,3}\|?\s*:?-+:?\s*(?:\|\s*:?-+:?\s*)*\|?\s*$/;

        function isTableDelimiter(line) {
            return line.indexOf('|') >= 0 && line.indexOf('-') >= 0 && TABLE_DELIMITER.test(line);
        }

        function spaceTables(markdown) {
            var lines = markdown.replace(/\r\n?/g, '\n').split('\n');
            var out = [];
            var fence = null;
            for (var i = 0; i < lines.length; i++) {
                var line = lines[i];
                var mark = /^ {0,3}(`{3,}|~{3,})/.exec(line);
                if (fence) {
                    if (mark && mark[1].charAt(0) === fence.charAt(0) && mark[1].length >= fence.length &&
                        /^ {0,3}(`{3,}|~{3,})\s*$/.test(line)) {
                        fence = null;
                    }
                } else if (mark) {
                    fence = mark[1];
                } else if (line.indexOf('|') >= 0 && i + 1 < lines.length && isTableDelimiter(lines[i + 1]) &&
                    out.length && out[out.length - 1].trim() !== '' && out[out.length - 1].indexOf('|') < 0) {
                    out.push('');
                }
                out.push(line);
            }
            return out.join('\n');
        }

        // 回复里的公式（$...$、$$...$$、\(...\)、\[...\]）：交给 KaTeX，和文章正文同一套（article-math.js）
        function renderMath(element) {
            if (typeof window.renderArticleMath === 'function') {
                window.renderArticleMath(element).catch(function () {
                });
            }
        }

        // 应用代码高亮
        function applyCodeHighlight(element) {
            if (typeof hljs === 'undefined') {
                console.warn('Highlight.js not loaded');
                return;
            }

            try {
                // 查找所有代码块并应用高亮
                var codeBlocks = element.querySelectorAll('pre code');
                codeBlocks.forEach(function (block) {
                    // 添加hljs类以确保样式一致
                    block.classList.add('hljs');
                    // 应用高亮（站点是 highlight.js v9.9，只有 highlightBlock）
                    (hljs.highlightElement || hljs.highlightBlock).call(hljs, block);
                });
            } catch (e) {
                console.error('代码高亮应用错误:', e);
            }
        }

        // 将Markdown转换为HTML
        function markdownToHtml(markdown) {
            if (!markdown) return '';

            // 确保marked已配置
            configureMarked();

            if (typeof marked === 'undefined') {
                // 如果marked未加载，回退到简单处理
                return escapeHtml(markdown).replace(/\n/g, '<br>');
            }

            try {
                // 使用marked解析Markdown；公式先摘出来（markdown-math.js），不然下划线、反斜杠会被当成 Markdown 吃掉
                var source = spaceTables(markdown);
                var math = window.MarkdownMath ? window.MarkdownMath.protect(source) : null;
                var html = marked.parse(math ? math.text : source);
                return math ? window.MarkdownMath.restore(html, math.list) : html;
            } catch (e) {
                console.error('Markdown解析错误:', e);
                return escapeHtml(markdown).replace(/\n/g, '<br>');
            }
        }

        // 渲染单条消息（用于历史消息，直接渲染Markdown）
        function renderMessage(message) {
            var messageDiv = document.createElement('div');
            messageDiv.className = 'ai-chat-message ' + message.role;
            messageDiv.setAttribute('data-message-id', message.id || (message.id = newTaskId()));

            var time = formatTime(message.time);

            // 解析Markdown内容
            var contentHtml = markdownToHtml(message.content);

            // 用户消息右对齐，AI消息左对齐
            var alignStyle = message.role === 'user' ? 'text-align: right;' : 'text-align: left;';

            // AI消息添加免责声明（暂停状态不添加）
            var disclaimerHtml = message.role === 'ai' && !message.paused ?
                '<div class="ai-disclaimer">以上内容由AI生成，仅供参考。</div>' : '';

            // 构建操作按钮HTML
            var actionsHtml = '';
            if (message.role === 'user') {
                // 用户消息：复制按钮
                actionsHtml = '<div class="ai-chat-message-actions">' +
                    COPY_BUTTON +
                    '</div>';
            } else if (message.paused && !hasNewConversationStarted) {
                // 暂停状态的AI消息：复制、重新生成、继续生成（仅当没有新对话开始时显示继续生成）
                actionsHtml = '<div class="ai-chat-message-actions">' +
                    COPY_BUTTON + REGENERATE_BUTTON + RESUME_BUTTON +
                    '</div>';
            } else {
                // 正常AI消息：复制和重新生成按钮
                actionsHtml = '<div class="ai-chat-message-actions">' +
                    COPY_BUTTON + REGENERATE_BUTTON +
                    '</div>';
            }

            messageDiv.innerHTML =
                '<div style="width: 100%; ' + alignStyle + '">' +
                '<div class="ai-chat-message-content markdown-body">' + contentHtml + '</div>' +
                disclaimerHtml +
                '<div class="ai-chat-message-time">' + time + '</div>' +
                actionsHtml +
                '</div>';

            messagesContainer.appendChild(messageDiv);

            // 应用代码高亮
            var contentDiv = messageDiv.querySelector('.ai-chat-message-content');
            if (contentDiv) {
                applyCodeHighlight(contentDiv);
                // 处理代码块（添加复制按钮等）
                processCodeBlocks(contentDiv);
                renderMath(contentDiv);
            }
        }

        // 渲染带打字机效果的消息（用于实时AI回复）- 支持实时Markdown解析
        function renderMessageWithTyping(message) {
            var messageDiv = document.createElement('div');
            messageDiv.className = 'ai-chat-message ' + message.role;
            messageDiv.setAttribute('data-message-id', message.id || (message.id = newTaskId()));

            var time = formatTime(message.time);
            var contentDiv = document.createElement('div');
            // 用户消息右对齐，AI消息左对齐
            contentDiv.style.width = '100%';
            contentDiv.style.textAlign = message.role === 'user' ? 'right' : 'left';

            var messageContentDiv = document.createElement('div');
            messageContentDiv.className = 'ai-chat-message-content typing markdown-body';

            // AI消息添加免责声明
            var disclaimerDiv = null;
            if (message.role === 'ai') {
                disclaimerDiv = document.createElement('div');
                disclaimerDiv.className = 'ai-disclaimer';
                disclaimerDiv.textContent = '以上内容由AI生成，仅供参考。';
                disclaimerDiv.style.display = 'none'; // 打字完成前隐藏
            }

            // 创建暂停按钮
            var pauseBtnDiv = null;
            if (message.role === 'ai') {
                pauseBtnDiv = document.createElement('button');
                pauseBtnDiv.className = 'ai-chat-pause-btn';
                pauseBtnDiv.innerHTML = '<i class="fas fa-pause"></i> 暂停生成';
            }

            // 创建操作按钮容器（打字完成后显示）
            var actionsDiv = document.createElement('div');
            actionsDiv.className = 'ai-chat-message-actions';
            actionsDiv.style.display = 'none'; // 打字完成前隐藏
            if (message.role === 'user') {
                actionsDiv.innerHTML =
                    COPY_BUTTON;
            } else {
                actionsDiv.innerHTML =
                    COPY_BUTTON + REGENERATE_BUTTON;
            }

            var timeDiv = document.createElement('div');
            timeDiv.className = 'ai-chat-message-time';
            timeDiv.textContent = time;

            contentDiv.appendChild(messageContentDiv);
            if (disclaimerDiv) {
                contentDiv.appendChild(disclaimerDiv);
            }
            contentDiv.appendChild(timeDiv);
            contentDiv.appendChild(actionsDiv);
            messageDiv.appendChild(contentDiv);
            messagesContainer.appendChild(messageDiv);

            // 保存当前AI消息引用
            currentAIMessageDiv = messageDiv;
            currentMessageContent = '';

            // 打字机效果 - 实时Markdown解析
            var text = message.content;
            var index = 0;
            var currentText = '';
            var textNode = document.createTextNode('');
            messageContentDiv.appendChild(textNode);
            var step = Math.max(6, Math.ceil(text.length / 90));
            if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) step = text.length;

            // 创建打字机控制器
            typingController = {
                paused: false,
                stopped: false,
                timeoutId: null
            };

            // 设置恢复回调
            resumeCallback = function () {
                if (typingController && !typingController.stopped) {
                    typingController.paused = false;
                    typeWriter();
                }
            };

            function typeWriter() {
                if (typingController && typingController.stopped) return;
                if (typingController && typingController.paused) {
                    // 保存当前进度，等待恢复
                    currentMessageContent = currentText;
                    return;
                }

                if (index < text.length) {
                    var part = text.slice(index, index + step);
                    index += part.length;
                    currentText += part;
                    currentMessageContent = currentText;
                    textNode.appendData(part);
                    scrollToBottom();
                    typingController.timeoutId = setTimeout(typeWriter, 24);
                } else {
                    // 打字完成，最终渲染Markdown
                    typingController.stopped = true;
                    aiGenerationState = 'completed';
                    updateInputState();

                    {
                        messageContentDiv.classList.remove('typing');
                        // 最终完整渲染
                        messageContentDiv.innerHTML = markdownToHtml(text);
                        // 显示免责声明
                        if (disclaimerDiv) {
                            disclaimerDiv.style.display = 'block';
                        }
                        // 显示操作按钮（复制、重新生成）
                        actionsDiv.innerHTML =
                            COPY_BUTTON + REGENERATE_BUTTON;
                        actionsDiv.style.display = 'flex';
                        // 应用代码高亮
                        applyCodeHighlight(messageContentDiv);
                        // 处理代码块（添加复制按钮等）
                        processCodeBlocks(messageContentDiv);
                        renderMath(messageContentDiv);

                        // 清空当前消息引用
                        currentAIMessageDiv = null;
                        resumeCallback = null;
                    }
                }
            }

            // 开始打字
            typeWriter();
        }

        // 渲染所有消息
        function renderMessages() {
            messagesContainer.innerHTML = '';
            messagesContainer.appendChild(welcomeDiv);

            if (messages.length > 0) {
                welcomeDiv.style.display = 'none';
                messages.forEach(function (message) {
                    renderMessage(message);
                });
            } else {
                welcomeDiv.style.display = 'block';
            }

            scrollToBottom();
        }

        // 显示加载状态
        function showLoading() {
            var loadingDiv = document.createElement('div');
            loadingDiv.className = 'ai-chat-message ai ai-chat-loading-container';
            loadingDiv.id = 'aiChatLoading';
            loadingDiv.innerHTML =
                '<div style="width: 100%; text-align: left;">' +
                '<div class="ai-chat-loading">' +
                '<div class="ai-chat-loading-dots">' +
                '<span></span><span></span><span></span>' +
                '</div>' +
                '<span class="ai-chat-loading-text"></span>' +
                '</div>' +
                '<div class="ai-chat-message-actions" style="display: none;"></div>' +
                '</div>';
            messagesContainer.appendChild(loadingDiv);

            // 将loading div设置为当前AI消息，以便暂停时使用
            currentAIMessageDiv = loadingDiv;

            scrollToBottom();
        }

        // 隐藏加载状态
        function hideLoading() {
            var loadingDiv = document.getElementById('aiChatLoading');
            if (loadingDiv) {
                loadingDiv.remove();
            }
        }

        // 复制消息内容
        window.copyMessageContent = function (btn) {
            var messageDiv = btn.closest('.ai-chat-message');
            var contentDiv = messageDiv.querySelector('.ai-chat-message-content');

            // 如果没有内容（如思考暂停状态），显示提示
            if (!contentDiv) {
                if (typeof showErrorToast === 'function') {
                    showErrorToast('暂无内容可复制');
                }
                return;
            }

            var text = contentDiv.innerText;

            // 如果内容为空，显示提示
            if (!text || text.trim() === '') {
                if (typeof showErrorToast === 'function') {
                    showErrorToast('暂无内容可复制');
                }
                return;
            }

            navigator.clipboard.writeText(text).then(function () {
                // 显示成功提示
                if (typeof showSuccessToast === 'function') {
                    showSuccessToast('内容已复制到剪贴板');
                }
                // 临时改变按钮状态
                btn.classList.add('copied');
                btn.innerHTML = '<i class="fas fa-check"></i>';
                setTimeout(function () {
                    btn.classList.remove('copied');
                    btn.innerHTML = '<i class="far fa-clone"></i>';
                }, 2000);
            }).catch(function (err) {
                console.error('复制失败:', err);
                if (typeof showErrorToast === 'function') {
                    showErrorToast('复制失败，请手动复制');
                }
            });
        };

        // 重新生成消息
        window.regenerateMessage = function (btn) {
            // 如果当前有正在进行的生成，先停止
            forgetTask(activeTaskId);
            stopTyping();

            // 重置状态
            aiGenerationState = 'idle';
            currentAIMessageDiv = null;
            resumeCallback = null;
            pendingResponse = null;
            updateInputState();

            var messageDiv = btn.closest('.ai-chat-message');
            var messagesContainer = document.getElementById('aiChatMessages');

            // 找到当前AI消息对应的用户消息
            var allMessages = Array.from(messagesContainer.querySelectorAll('.ai-chat-message'));
            var currentIndex = allMessages.indexOf(messageDiv);
            var userMessageDiv = null;

            // 向上查找最近的用户消息
            for (var i = currentIndex - 1; i >= 0; i--) {
                if (allMessages[i].classList.contains('user')) {
                    userMessageDiv = allMessages[i];
                    break;
                }
            }

            if (userMessageDiv) {
                // 获取用户消息内容
                var userContentDiv = userMessageDiv.querySelector('.ai-chat-message-content');
                var question = userContentDiv ? userContentDiv.innerText : '';

                // 删除当前AI消息及之后的所有消息
                for (var j = currentIndex; j < allMessages.length; j++) {
                    allMessages[j].remove();
                }

                // 从messages数组中移除
                var messageIndex = messages.findIndex(function (m) {
                    return m.role === 'user' && String(m.id) === userMessageDiv.getAttribute('data-message-id');
                });
                if (messageIndex !== -1) {
                    question = messages[messageIndex].content;
                    messages = messages.slice(0, messageIndex + 1);
                    saveChatHistory();
                }

                // 显示加载状态并重新调用AI
                showLoading();
                callAIAPI(question);
            }
        };

        // 滚动到底部
        function scrollToBottom() {
            messagesContainer.scrollTop = messagesContainer.scrollHeight;
        }

        // 自动调整输入框高度
        function autoResizeInput() {
            input.style.height = 'auto';
            var newHeight = Math.min(input.scrollHeight, 120);
            input.style.height = newHeight + 'px';
        }

        // 更新输入框和发送按钮状态
        function updateInputState() {
            var hasContent = input.value.trim();

            // 根据AI生成状态更新按钮
            if (aiGenerationState === 'thinking') {
                // AI思考中（loading状态），禁用暂停按钮
                sendBtn.disabled = true;
                sendBtn.innerHTML = '<i class="fas fa-pause"></i>';
                sendBtn.title = '请稍候...';
                sendBtn.classList.remove('paused');
                input.disabled = true;
            } else if (aiGenerationState === 'generating') {
                // AI正在生成中（打字机效果），启用暂停按钮
                sendBtn.disabled = false;
                sendBtn.innerHTML = '<i class="fas fa-pause"></i>';
                sendBtn.title = '暂停生成';
                sendBtn.classList.remove('paused');
                input.disabled = true;
            } else if (aiGenerationState === 'paused') {
                // AI已暂停，显示发送按钮样式，输入框为空时置灰
                sendBtn.disabled = !hasContent;
                sendBtn.innerHTML = '<i class="fas fa-paper-plane"></i>';
                sendBtn.title = '发送消息';
                sendBtn.classList.remove('paused');
                input.disabled = false;
            } else {
                // 正常状态
                sendBtn.disabled = !hasContent || isLoading;
                sendBtn.innerHTML = '<i class="fas fa-paper-plane"></i>';
                sendBtn.title = '发送消息';
                sendBtn.classList.remove('paused');
                input.disabled = false;
            }
        }

        // 暂停/继续生成
        function togglePauseResume() {
            if (aiGenerationState === 'thinking' || aiGenerationState === 'generating') {
                // 暂停生成
                pauseGeneration();
            } else if (aiGenerationState === 'paused') {
                // 继续生成
                resumeGeneration();
            }
        }

        // 暂停生成
        function pauseGeneration() {
            if (typingController) {
                typingController.paused = true;
                if (typingController.timeoutId) {
                    clearTimeout(typingController.timeoutId);
                }
            }

            // 保存暂停前的状态，用于判断是思考中暂停还是生成中暂停
            var wasThinking = aiGenerationState === 'thinking';

            aiGenerationState = 'paused';
            isLoading = false; // 暂停时重置isLoading，允许用户发送新消息
            updateInputState();

            // 如果是思考状态暂停，将loading消息转换为正式的暂停消息
            if (wasThinking && currentAIMessageDiv && currentAIMessageDiv.id === 'aiChatLoading') {
                // 移除loading消息的id，使其成为正式消息
                currentAIMessageDiv.removeAttribute('id');
                currentAIMessageDiv.classList.remove('ai-chat-loading-container');

                // 更新消息内容
                var messageContent = currentAIMessageDiv.querySelector('.ai-chat-loading');
                if (messageContent) {
                    messageContent.className = 'ai-chat-message-content';
                    messageContent.innerHTML = '用户手动停止';
                }

                // 添加时间
                var timeDiv = document.createElement('div');
                timeDiv.className = 'ai-chat-message-time';
                timeDiv.textContent = formatTime(new Date().toISOString());
                currentAIMessageDiv.querySelector('div[style*="width: 100%"]').appendChild(timeDiv);

                // 添加操作按钮容器
                var actionsDiv = document.createElement('div');
                actionsDiv.className = 'ai-chat-message-actions';
                actionsDiv.innerHTML =
                    COPY_BUTTON + REGENERATE_BUTTON + RESUME_BUTTON;
                currentAIMessageDiv.querySelector('div[style*="width: 100%"]').appendChild(actionsDiv);

                // 保存到历史记录
                var pausedMessage = {
                    role: 'ai',
                    content: '用户手动停止',
                    time: new Date().toISOString(),
                    paused: true, // 标记为暂停状态
                    pendingResponse: pendingResponse // 保存待处理的响应
                };
                messages.push(pausedMessage);
                saveChatHistory();
            } else if (currentAIMessageDiv) {
                // 生成状态暂停，更新操作按钮
                updateMessageActionsForPausedState(currentAIMessageDiv);

                // 保存当前消息内容到历史记录（如果已有内容）
                var contentDiv = currentAIMessageDiv.querySelector('.ai-chat-message-content');
                if (contentDiv && currentMessageContent && currentMessageContent.trim() !== '') {
                    // 更新最后一条AI消息的内容
                    var lastMessage = messages[messages.length - 1];
                    if (lastMessage && lastMessage.role === 'ai') {
                        lastMessage.content = currentMessageContent;
                        lastMessage.paused = true;
                        saveChatHistory();
                    }
                }
            }
        }

        // 继续生成
        function resumeGeneration() {
            // 检查是否有待处理的响应（思考中被暂停的情况）
            if (pendingResponse) {
                var data = pendingResponse;
                pendingResponse = null;

                // 移除loading消息
                if (currentAIMessageDiv && currentAIMessageDiv.id === 'aiChatLoading') {
                    currentAIMessageDiv.remove();
                    currentAIMessageDiv = null;
                }

                if (data.success && data.answer) {
                    aiGenerationState = 'generating';
                    updateInputState();
                    addMessage('ai', data.answer, true); // 启用打字机效果
                } else {
                    aiGenerationState = 'completed';
                    updateInputState();
                    addMessage('ai', data.message || '抱歉，我暂时无法回答您的问题，请稍后再试。', false);
                }
                return;
            }

            aiGenerationState = 'generating';
            updateInputState();

            // 更新当前AI消息显示生成中的操作按钮
            if (currentAIMessageDiv) {
                updateMessageActionsForGeneratingState(currentAIMessageDiv);
            }

            // 执行恢复回调
            if (resumeCallback) {
                resumeCallback();
            }
        }

        // 更新消息操作按钮为暂停状态（显示复制、重新生成、继续生成）
        function updateMessageActionsForPausedState(messageDiv) {
            var actionsDiv = messageDiv.querySelector('.ai-chat-message-actions');
            if (actionsDiv) {
                actionsDiv.innerHTML =
                    COPY_BUTTON + REGENERATE_BUTTON + RESUME_BUTTON;
                actionsDiv.style.display = 'flex';
            }
        }

        // 更新消息操作按钮为生成中状态（隐藏操作按钮）
        function updateMessageActionsForGeneratingState(messageDiv) {
            var actionsDiv = messageDiv.querySelector('.ai-chat-message-actions');
            if (actionsDiv) {
                actionsDiv.style.display = 'none';
            }
        }

        // 从消息操作按钮继续生成
        window.resumeFromMessage = function (btn) {
            var messageDiv = btn.closest('.ai-chat-message');

            // 找到对应的历史消息
            var messageIndex = -1;
            var allMessages = Array.from(messagesContainer.querySelectorAll('.ai-chat-message.ai'));
            for (var i = 0; i < allMessages.length; i++) {
                if (allMessages[i] === messageDiv) {
                    messageIndex = i;
                    break;
                }
            }

            // 在历史记录中找到对应的暂停消息
            var pausedMsgIndex = -1;
            var aiMessageCount = 0;
            for (var j = 0; j < messages.length; j++) {
                if (messages[j].role === 'ai') {
                    if (aiMessageCount === messageIndex) {
                        pausedMsgIndex = j;
                        break;
                    }
                    aiMessageCount++;
                }
            }

            // 如果有待处理的响应，恢复它
            if (pausedMsgIndex !== -1 && messages[pausedMsgIndex].pendingResponse) {
                pendingResponse = messages[pausedMsgIndex].pendingResponse;
                // 移除这条暂停消息
                messages.splice(pausedMsgIndex, 1);
                saveChatHistory();
            }

            // 设置当前AI消息引用
            currentAIMessageDiv = messageDiv;

            // 先更新UI状态，让发送按钮立即变为暂停状态
            aiGenerationState = 'generating';
            updateInputState();

            // 隐藏消息操作按钮
            if (messageDiv) {
                updateMessageActionsForGeneratingState(messageDiv);
            }

            // 执行恢复生成
            resumeGeneration();
        };

        // 格式化时间
        function formatTime(timeString) {
            var date = new Date(timeString);
            var month = (date.getMonth() + 1).toString().padStart(2, '0');
            var day = date.getDate().toString().padStart(2, '0');
            var hours = date.getHours().toString().padStart(2, '0');
            var minutes = date.getMinutes().toString().padStart(2, '0');
            var seconds = date.getSeconds().toString().padStart(2, '0');
            return month + '月' + day + '日 ' + hours + ':' + minutes + ':' + seconds;
        }

        // HTML转义
        function escapeHtml(text) {
            if (!text) return '';
            var div = document.createElement('div');
            div.textContent = text;
            return div.innerHTML;
        }

        // 保存对话历史到localStorage
        function saveChatHistory() {
            try {
                localStorage.setItem(storageKey, JSON.stringify(messages));
            } catch (e) {
                console.warn('保存对话历史失败:', e);
            }
        }

        // 加载对话历史
        function loadChatHistory() {
            try {
                var saved = localStorage.getItem(storageKey);
                if (saved) {
                    messages = JSON.parse(saved);
                    messages.forEach(function (m) { if (!m.id) m.id = newTaskId(); });
                    if (messages.length > 0) {
                        renderMessages();
                        // 显示未读标记（显示用户发起的对话数）
                        if (!isOpen) {
                            updateBadgeCount();
                        }
                    }
                }
            } catch (e) {
                console.warn('加载对话历史失败:', e);
                messages = [];
            }
        }

        // 启动
        init();
    })();
