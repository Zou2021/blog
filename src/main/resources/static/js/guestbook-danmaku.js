/* 留言板弹幕墙：拉取留言做弹幕，点弹幕定位到那条留言。
   （2026-10-09 前叫 extracted/pinghsu-links-2.js，从云笺模板的内联脚本抽出来的） */
(function () {
        var renderFrame = null;
        var renderVersion = 0;
        var forceRefreshRequested = false;
        var wallState = {
            token: 0,
            messages: [],
            samplePool: [],
            sampleLoaded: false,
            loadPromise: null,
            queue: [],
            activeKeys: new Set(),
            timers: new Set(),
            layout: null,
            tracks: [],
            lastKey: '',
            running: false,
            screen: null
        };

        function getDanmakuWall() {
            return document.getElementById('message-danmaku-wall');
        }

        function getDanmakuLabel(name) {
            var wall = getDanmakuWall();
            return wall && wall.dataset ? (wall.dataset[name] || '') : '';
        }

        function readDanmakuToken(styles, name) {
            var value = parseFloat(styles.getPropertyValue(name));
            if (!Number.isFinite(value) || value <= 0) {
                throw new Error('Invalid danmaku token: ' + name);
            }
            return value;
        }

        function measureDanmakuLayout(screen) {
            var styles = window.getComputedStyle(screen);
            var inset = readDanmakuToken(styles, '--danmaku-screen-inset');
            var configuredLaneCount = Math.max(
                1,
                Math.round(readDanmakuToken(styles, '--danmaku-lane-count'))
            );
            var laneSize = readDanmakuToken(styles, '--danmaku-lane-size');
            var itemHeight = readDanmakuToken(styles, '--danmaku-item-height');
            var itemGap = readDanmakuToken(styles, '--danmaku-item-gap');
            var speed = readDanmakuToken(styles, '--danmaku-speed');
            var launchInterval = readDanmakuToken(styles, '--danmaku-launch-interval');
            var occupiedHeight = itemHeight + (configuredLaneCount - 1) * laneSize;
            var laneOffset = Math.max(
                inset,
                Math.floor((screen.clientHeight - occupiedHeight) / 2)
            );
            var geometricLaneCount = Math.max(
                1,
                Math.floor((screen.clientHeight - laneOffset - itemHeight) / laneSize) + 1
            );

            return {
                width: screen.clientWidth,
                inset: inset,
                laneOffset: laneOffset,
                laneSize: laneSize,
                itemGap: itemGap,
                speed: speed,
                launchInterval: launchInterval,
                laneCount: Math.min(configuredLaneCount, geometricLaneCount)
            };
        }

        function getDirectChildByClass(parent, className) {
            if (!parent) return null;
            for (var i = 0; i < parent.children.length; i++) {
                if (parent.children[i].classList && parent.children[i].classList.contains(className)) {
                    return parent.children[i];
                }
            }
            return null;
        }

        function getDanmakuEmoji(image) {
            if (!image) return null;
            var rawSrc = image.getAttribute('src') || '';
            if (!rawSrc) return null;

            try {
                var parsedUrl = new URL(rawSrc, window.location.href);
                var match = parsedUrl.pathname.match(/\/static\/img\/emoji\/([a-zA-Z0-9_@-]+)\.png$/i);
                if (!match || parsedUrl.origin !== window.location.origin) return null;
                return {
                    name: match[1],
                    src: parsedUrl.pathname + parsedUrl.search,
                    alt: image.getAttribute('alt') || ('[' + match[1] + ']')
                };
            } catch (error) {
                return null;
            }
        }

        function collectMessageParts(node, result) {
            if (!node || !node.childNodes) return;

            Array.prototype.forEach.call(node.childNodes, function (child) {
                if (child.nodeType === 3) {
                    result.parts.push({type: 'text', value: child.nodeValue || ''});
                    return;
                }
                if (child.nodeType !== 1) return;

                var tagName = (child.tagName || '').toUpperCase();
                if (tagName === 'SCRIPT' || tagName === 'STYLE' || tagName === 'BUTTON') return;
                if (tagName === 'IMG') {
                    var emoji = getDanmakuEmoji(child);
                    if (emoji) {
                        result.parts.push({
                            type: 'emoji',
                            name: emoji.name,
                            src: emoji.src,
                            alt: emoji.alt
                        });
                    } else {
                        result.hasRealImage = true;
                    }
                    return;
                }
                if (tagName === 'BR') {
                    result.parts.push({type: 'text', value: ' '});
                    return;
                }

                collectMessageParts(child, result);
            });
        }

        function normalizeMessageParts(rawParts) {
            var merged = [];
            rawParts.forEach(function (part) {
                if (part.type === 'text') {
                    if (merged.length && merged[merged.length - 1].type === 'text') {
                        merged[merged.length - 1].value += part.value;
                    } else {
                        merged.push({type: 'text', value: part.value});
                    }
                    return;
                }
                merged.push(part);
            });

            return merged.reduce(function (normalized, part) {
                if (part.type === 'emoji') {
                    normalized.push(part);
                    return normalized;
                }

                var value = (part.value || '').replace(/\s+/g, ' ');
                if (value.trim()) {
                    normalized.push({type: 'text', value: value});
                }
                return normalized;
            }, []);
        }

        function summarizeMessageParts(parts) {
            return parts.map(function (part) {
                return part.type === 'emoji' ? '[:' + part.name + ':]' : part.value;
            }).join('').replace(/\s+/g, ' ').trim();
        }

        function parseMessageContent(contentEl) {
            var raw = {parts: [], hasRealImage: false};
            collectMessageParts(contentEl, raw);
            var parts = normalizeMessageParts(raw.parts);
            if (!parts.length && raw.hasRealImage) {
                parts.push({type: 'text', value: getDanmakuLabel('imageLabel')});
            }
            return {
                parts: parts,
                text: summarizeMessageParts(parts),
                hasRealImage: raw.hasRealImage
            };
        }

        function parseMessageHtml(html) {
            // 用 <template> 解析：塞进普通 div 的 innerHTML 时浏览器会立刻下载里面每一张图，
            // 接口一次给几百条留言，弹幕里图片只显示成「[图片]」，白下好几 MB（表情包 GIF 单张近 3 MB）
            var holder = document.createElement('template');
            holder.innerHTML = html || '';
            return parseMessageContent(holder.content || holder);
        }

        function buildCommentAnchorUrl(commentId) {
            var target = new URL(window.location.href);
            target.searchParams.set('commentId', commentId);
            target.hash = '';
            return target.pathname + target.search;
        }

        function addMessage(messages, seen, author, avatar, content, key, commentId, anchorUrl) {
            if (!content || !content.parts || !content.parts.length) return;
            var normalizedKey = String(key || content.text).replace(/\s+/g, ' ').trim();
            if (!normalizedKey || seen[normalizedKey]) return;
            seen[normalizedKey] = true;
            var normalizedCommentId = commentId ? String(commentId).replace(/[^\d]/g, '') : '';

            messages.push({
                author: String(author || '').replace(/\s+/g, ' ').trim(),
                avatar: avatar || '',
                text: content.text,
                parts: content.parts,
                hasRealImage: content.hasRealImage,
                key: normalizedKey,
                commentId: normalizedCommentId,
                anchorUrl: normalizedCommentId ? (anchorUrl || buildCommentAnchorUrl(normalizedCommentId)) : ''
            });
        }

        function collectMessagesFromRecords(records) {
            var messages = [];
            var seen = Object.create(null);

            records.forEach(function (record, index) {
                if (!record) return;
                var content = parseMessageHtml(record.content || '');
                var key = record.id ? 'comment-' + record.id : 'api-' + index + '-' + content.text;
                addMessage(messages, seen, record.nickname, record.avatarThumb || record.avatar, content, key, record.id, record.anchorUrl);
            });

            return messages;
        }

        function collectTopLevelMessagesFromPage() {
            var root = document.querySelector('#comment-container .ui.threaded.comments');
            if (!root) return [];

            var messages = [];
            var seen = Object.create(null);
            Array.prototype.forEach.call(root.children, function (commentEl) {
                if (!commentEl.classList || !commentEl.classList.contains('comment')) return;

                var contentBlock = getDirectChildByClass(commentEl, 'content');
                if (!contentBlock) return;

                var authorBlock = getDirectChildByClass(contentBlock, 'author');
                var author = authorBlock ? (authorBlock.textContent || '').replace(/\s+/g, ' ').trim() : '';

                var avatarEl = getDirectChildByClass(commentEl, 'avatar');
                var avatarImg = avatarEl ? avatarEl.querySelector('img') : null;
                var textBlock = getDirectChildByClass(contentBlock, 'text');
                var contentEl = textBlock ? textBlock.querySelector('.comment-content') : null;
                var content = parseMessageContent(contentEl);

                var idMatch = (commentEl.id || '').match(/^comment-(\d+)$/);
                var commentId = idMatch ? idMatch[1] : '';
                addMessage(
                    messages,
                    seen,
                    author,
                    avatarImg ? avatarImg.src : '',
                    content,
                    commentEl.id || content.text,
                    commentId
                );
            });

            return messages;
        }

        function scrollToDanmakuTarget(element) {
            if (!element) return;
            if (typeof window.scrollToCommentElement === 'function') {
                window.scrollToCommentElement(element);
                return;
            }

            element.scrollIntoView({behavior: 'smooth', block: 'start'});
            if (window.CommentLocatePulse) {
                window.CommentLocatePulse.show(element);
            }
        }

        function openDanmakuComment(commentId, anchorUrl) {
            if (!commentId) return;
            var target = document.getElementById('comment-' + commentId);
            if (target) {
                scrollToDanmakuTarget(target);
                if (window.history && window.history.replaceState) {
                    window.history.replaceState(null, '', buildCommentAnchorUrl(commentId));
                }
                return;
            }

            if (window.AirPageTransition && typeof window.AirPageTransition.show === 'function') {
                window.AirPageTransition.show();
            }
            window.location.href = anchorUrl || buildCommentAnchorUrl(commentId);
        }

        function bindDanmakuScreenEvents(screen) {
            if (!screen || screen.dataset.danmakuClickBound === '1') return;
            screen.dataset.danmakuClickBound = '1';

            screen.addEventListener('click', function (event) {
                var item = event.target.closest ? event.target.closest('.message-danmaku-item') : null;
                if (!item || !screen.contains(item) || !item.dataset.commentId) return;
                event.preventDefault();
                openDanmakuComment(item.dataset.commentId, item.dataset.anchorUrl);
            });

            screen.addEventListener('keydown', function (event) {
                if (event.key !== 'Enter' && event.key !== ' ') return;
                var item = event.target.closest ? event.target.closest('.message-danmaku-item') : null;
                if (!item || !screen.contains(item) || !item.dataset.commentId) return;
                event.preventDefault();
                openDanmakuComment(item.dataset.commentId, item.dataset.anchorUrl);
            });
        }

        function setDanmakuSamplePool(messages) {
            wallState.samplePool = messages.slice();
            wallState.sampleLoaded = true;
            return wallState.samplePool.slice();
        }

        async function loadDanmakuWallMessages(forceRefresh) {
            if (!forceRefresh && wallState.sampleLoaded) {
                return wallState.samplePool.slice();
            }

            if (!window.fetch) {
                return setDanmakuSamplePool(collectTopLevelMessagesFromPage());
            }

            if (!forceRefresh && wallState.loadPromise) {
                return wallState.loadPromise;
            }

            var wall = getDanmakuWall();
            var sourceUrl = wall && wall.dataset ? wall.dataset.sourceUrl : '';
            if (!sourceUrl) {
                return setDanmakuSamplePool(collectTopLevelMessagesFromPage());
            }

            wallState.loadPromise = fetch(sourceUrl, {
                credentials: 'same-origin'
            })
                .then(function (response) {
                    if (!response.ok) {
                        throw new Error('comments api failed: ' + response.status);
                    }
                    return response.json();
                })
                .then(function (records) {
                    var apiMessages = Array.isArray(records) ? collectMessagesFromRecords(records) : [];
                    return setDanmakuSamplePool(apiMessages.length ? apiMessages : collectTopLevelMessagesFromPage());
                })
                .catch(function (error) {
                    console.warn('留言弹幕接口加载失败，使用当前页留言兜底:', error);
                    return setDanmakuSamplePool(collectTopLevelMessagesFromPage());
                })
                .then(function (messages) {
                    wallState.loadPromise = null;
                    return messages;
                }, function (error) {
                    wallState.loadPromise = null;
                    throw error;
                });

            return wallState.loadPromise;
        }

        function shuffleList(list) {
            var copy = list.slice();
            for (var i = copy.length - 1; i > 0; i--) {
                var j = Math.floor(Math.random() * (i + 1));
                var tmp = copy[i];
                copy[i] = copy[j];
                copy[j] = tmp;
            }
            return copy;
        }

        function clearWallTimers() {
            wallState.timers.forEach(function (timer) {
                window.clearTimeout(timer);
            });
            wallState.timers.clear();
        }

        function getLaneReleaseDelay(itemWidth, layout) {
            return Math.ceil(((itemWidth + layout.itemGap) / layout.speed) * 1000);
        }

        function appendDanmakuContent(container, item) {
            var parts = item.parts && item.parts.length
                ? item.parts
                : [{type: 'text', value: item.text || ''}];

            parts.forEach(function (part) {
                if (part.type === 'emoji') {
                    var emoji = document.createElement('img');
                    emoji.className = 'message-danmaku-emoji';
                    emoji.src = part.src;
                    emoji.alt = part.alt;
                    emoji.decoding = 'async';
                    emoji.addEventListener('error', function () {
                        var fallback = document.createElement('span');
                        fallback.className = 'message-danmaku-emoji-fallback';
                        fallback.textContent = '[' + part.name + ']';
                        if (emoji.parentNode) {
                            emoji.parentNode.replaceChild(fallback, emoji);
                        }
                    }, {once: true});
                    container.appendChild(emoji);
                    return;
                }

                var copy = document.createElement('span');
                copy.className = 'message-danmaku-copy';
                copy.textContent = part.value || '';
                container.appendChild(copy);
            });
        }

        function buildDanmakuItem(item, lane, layout) {
            var node = document.createElement('div');
            var avatar = document.createElement('span');
            var text = document.createElement('span');

            node.className = 'message-danmaku-item';
            node.style.top = (layout.laneOffset + lane * layout.laneSize) + 'px';
            node.dataset.messageKey = item.key;
            if (item.commentId) {
                node.classList.add('is-clickable');
                node.dataset.commentId = item.commentId;
                node.dataset.anchorUrl = item.anchorUrl || buildCommentAnchorUrl(item.commentId);
                node.tabIndex = 0;
                node.setAttribute('role', 'button');
                // 名称取弹幕上的字（谁说了什么）；「查看这条留言」只留作提示。以前每条都叫「查看这条留言」，读屏分不出是哪条
                node.title = getDanmakuLabel('itemLabel');
            }

            avatar.className = 'message-danmaku-avatar';
            avatar.textContent = (item.author || '?').charAt(0);
            if (item.avatar) {
                var avatarImage = document.createElement('img');
                avatarImage.src = item.avatarThumb || item.avatar;
                avatarImage.alt = '';
                avatarImage.loading = 'lazy';
                avatarImage.decoding = 'async';
                avatarImage.addEventListener('error', function () {
                    if (avatarImage.parentNode) {
                        avatarImage.parentNode.removeChild(avatarImage);
                    }
                }, {once: true});
                avatar.appendChild(avatarImage);
            }

            text.className = 'message-danmaku-text';
            appendDanmakuContent(text, item);

            node.appendChild(avatar);
            node.appendChild(text);
            return node;
        }

        function refillMessageQueue() {
            var available = wallState.messages.filter(function (item) {
                return !wallState.activeKeys.has(item.key);
            });
            wallState.queue = shuffleList(available);

            if (wallState.queue.length > 1 && wallState.queue[0].key === wallState.lastKey) {
                var first = wallState.queue.shift();
                wallState.queue.push(first);
            }
        }

        function getNextMessage() {
            if (!wallState.queue.length) {
                refillMessageQueue();
            }

            while (wallState.queue.length) {
                var item = wallState.queue.shift();
                if (!wallState.activeKeys.has(item.key) && item.key !== wallState.lastKey) {
                    return item;
                }
                if (!wallState.activeKeys.has(item.key) && wallState.messages.length === 1) {
                    return item;
                }
            }

            return null;
        }

        function pickAvailableLane() {
            var now = Date.now();
            var available = [];
            for (var i = 0; i < wallState.tracks.length; i++) {
                if (wallState.tracks[i] <= now) {
                    available.push(i);
                }
            }
            if (!available.length) return -1;
            return available[Math.floor(Math.random() * available.length)];
        }

        function scheduleDanmakuLaunch(screen, token, delay) {
            var timer = window.setTimeout(function () {
                wallState.timers.delete(timer);
                launchDanmakuItem(screen, token);
            }, delay);
            wallState.timers.add(timer);
        }

        // 弹幕墙滚出视口时暂停：正在飘的停住、不发新的，回来接着飘。屏幕外的弹幕动画照样每帧要主线程更新样式，
        // 留言板页面又长，手机上滚动时每帧多花好几毫秒。暂停期间到点的发射记下来，恢复时补上；
        // 各轨道的「空出时间」顺延暂停的时长，不然恢复后新弹幕会叠到停在半路的旧弹幕上
        function setWallPaused(paused) {
            if (wallState.paused === paused) return;
            wallState.paused = paused;
            var screen = wallState.screen;
            var animations = screen && screen.getAnimations ? screen.getAnimations({subtree: true}) : [];
            if (paused) {
                wallState.pausedAt = Date.now();
                animations.forEach(function (animation) { animation.pause(); });
                return;
            }
            var pausedFor = Date.now() - (wallState.pausedAt || Date.now());
            wallState.tracks = wallState.tracks.map(function (releaseAt) {
                return releaseAt ? releaseAt + pausedFor : releaseAt;
            });
            animations.forEach(function (animation) { animation.play(); });
            var pending = wallState.launchPending || 0;
            wallState.launchPending = 0;
            if (screen && pending) {
                var interval = wallState.layout.launchInterval;
                for (var i = 0; i < pending; i++) {
                    scheduleDanmakuLaunch(screen, wallState.token, i * interval);
                }
            }
        }

        function launchDanmakuItem(screen, token) {
            if (token !== wallState.token || !screen || !document.body.contains(screen)) return;
            if (wallState.paused) {
                wallState.launchPending = (wallState.launchPending || 0) + 1;
                return;
            }
            // 明暗切换的天空动画播放期间先不发：新弹幕要量宽度、排版、提交一帧，合成线程偶尔要等它，日月会顿一下
            if (document.documentElement.classList.contains('blog-theme-switching')) {
                scheduleDanmakuLaunch(screen, token, 300);
                return;
            }

            // ResizeObserver rebuilds this geometry and its lanes together.
            var layout = wallState.layout;
            var lane = pickAvailableLane();
            var item = lane < 0 ? null : getNextMessage();
            if (lane < 0 || !item) {
                var now = Date.now();
                var nextLaneRelease = wallState.tracks.length
                    ? Math.min.apply(Math, wallState.tracks)
                    : now;
                scheduleDanmakuLaunch(
                    screen,
                    token,
                    Math.max(layout.launchInterval, nextLaneRelease - now)
                );
                return;
            }

            var node = buildDanmakuItem(item, lane, layout);
            node.classList.add('is-measuring');

            wallState.activeKeys.add(item.key);
            wallState.lastKey = item.key;

            node.addEventListener('animationend', function () {
                wallState.activeKeys.delete(item.key);
                if (node.parentNode) {
                    node.parentNode.removeChild(node);
                }
            }, {once: true});

            screen.appendChild(node);
            var itemWidth = node.getBoundingClientRect().width;
            var startX = layout.width + layout.itemGap;
            var endX = -itemWidth - layout.itemGap;
            var durationMs = Math.ceil(((startX - endX) / layout.speed) * 1000);
            node.style.setProperty('--danmaku-start', startX + 'px');
            node.style.setProperty('--danmaku-end', endX + 'px');
            node.style.setProperty('--danmaku-duration', durationMs + 'ms');
            node.classList.remove('is-measuring');

            wallState.tracks[lane] = Date.now() + getLaneReleaseDelay(itemWidth, layout);
            scheduleDanmakuLaunch(screen, token, layout.launchInterval);
        }

        function renderStaticDanmakuList(screen, messages, layout) {
            var fragment = document.createDocumentFragment();
            shuffleList(messages).slice(0, layout.laneCount).forEach(function (item) {
                fragment.appendChild(buildDanmakuItem(item, 0, layout));
            });
            screen.appendChild(fragment);
        }

        async function renderMessageDanmakuWall(forceRefresh) {
            var screen = document.getElementById('message-danmaku-screen');
            if (!screen) return;
            bindDanmakuScreenEvents(screen);
            screen.setAttribute('aria-busy', 'true');

            var currentRender = ++renderVersion;
            var messages = await loadDanmakuWallMessages(forceRefresh === true);
            if (currentRender !== renderVersion || !screen || !document.body.contains(screen)) return;

            wallState.token++;
            clearWallTimers();
            wallState.launchPending = 0;
            wallState.activeKeys.clear();
            wallState.queue = [];
            wallState.lastKey = '';
            wallState.running = false;
            wallState.screen = screen;
            screen.innerHTML = '';

            wallState.messages = shuffleList(messages);

            if (!wallState.messages.length) {
                var empty = document.createElement('div');
                empty.className = 'message-danmaku-empty';
                empty.textContent = getDanmakuLabel('emptyLabel');
                screen.appendChild(empty);
                screen.setAttribute('aria-busy', 'false');
                return;
            }

            var layout = measureDanmakuLayout(screen);
            wallState.layout = layout;
            wallState.tracks = new Array(layout.laneCount).fill(0);
            screen.setAttribute('aria-busy', 'false');

            if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
                wallState.running = true;
                renderStaticDanmakuList(screen, wallState.messages, layout);
                return;
            }

            var token = wallState.token;
            wallState.running = true;
            var firstWave = Math.min(layout.laneCount, wallState.messages.length);
            for (var i = 0; i < firstWave; i++) {
                scheduleDanmakuLaunch(screen, token, i * layout.launchInterval);
            }
        }

        function scheduleRenderMessageDanmakuWall(forceRefresh) {
            forceRefreshRequested = forceRefreshRequested || forceRefresh === true;
            if (renderFrame !== null) {
                window.cancelAnimationFrame(renderFrame);
            }
            renderFrame = window.requestAnimationFrame(function () {
                var shouldRefresh = forceRefreshRequested;
                forceRefreshRequested = false;
                renderFrame = null;
                renderMessageDanmakuWall(shouldRefresh);
            });
        }

        window.refreshMessageDanmakuWall = function (options) {
            scheduleRenderMessageDanmakuWall(options && options.force === true);
        };

        document.addEventListener('DOMContentLoaded', function () {
            var screen = document.getElementById('message-danmaku-screen');
            if (!screen) return;

            window.refreshMessageDanmakuWall();
            var offscreen = false, scrolling = false, scrollTimer = 0;
            function syncWallPaused() {
                setWallPaused(offscreen || scrolling);
            }
            if ('IntersectionObserver' in window) {
                new IntersectionObserver(function (entries) {
                    offscreen = !entries[entries.length - 1].isIntersecting;
                    syncWallPaused();
                }, {rootMargin: '120px 0px'}).observe(screen);
            }
            // 触屏上手指滚动时弹幕停住，停下 200 ms 后接着飘：页面滚动时每一帧主线程都要更新正在飘的十几条弹幕的样式，
            // 低端安卓（CPU 降速 4 倍实测）在留言板顶部滚动只剩 30 帧，停住后回到 60 帧。电脑性能够，照常飘。
            // 用捕获监听 document：窄屏时滚动的是 body，它的 scroll 事件不冒泡到 window
            if (window.matchMedia && window.matchMedia('(pointer: coarse)').matches) {
                document.addEventListener('scroll', function () {
                    if (!scrolling) {
                        scrolling = true;
                        syncWallPaused();
                    }
                    window.clearTimeout(scrollTimer);
                    scrollTimer = window.setTimeout(function () {
                        scrolling = false;
                        syncWallPaused();
                    }, 200);
                }, {passive: true, capture: true});
            }
            if ('ResizeObserver' in window) {
                wallState.resizeObserver = new ResizeObserver(function () {
                    scheduleRenderMessageDanmakuWall(false);
                });
                wallState.resizeObserver.observe(screen);
            } else {
                window.addEventListener('resize', scheduleRenderMessageDanmakuWall);
            }
        });
    })();
