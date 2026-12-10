/* 留言板右栏「抖音博客版」视频卡：换一个、连播、预加载下一个。
   （2026-10-09 前叫 extracted/pinghsu-links-1.js，从云笺模板的内联脚本抽出来的） */
(function () {
        var card = document.querySelector('.guestbook-video-card');
        var primaryVideo = document.getElementById('guestbook-video');
        var bufferVideo = document.getElementById('guestbook-video-buffer');
        var video = primaryVideo;
        var standbyVideo = bufferVideo;
        var status = document.getElementById('guestbook-video-status');
        var autoButton = document.getElementById('guestbook-video-auto');
        var nextButton = document.getElementById('guestbook-video-next');

        if (!card || !video || !standbyVideo || !status || !autoButton || !nextButton || !window.matchMedia) {
            return;
        }

        var desktopQuery = window.matchMedia('(min-width: 721px)');
        var apiUrl = card.getAttribute('data-api-url');
        var requestVersion = 0;
        var activeController = null;
        var prefetchVersion = 0;
        var prefetchController = null;
        var queuedVideo = null;
        var prefetchPending = false;
        var advanceWhenReady = false;
        var autoPlayEnabled = true;
        var prefetchFailed = false;
        var statusTimer = null;
        // 访客真正开始看（按了播放或「下一个」）之前，当前和下一条都只取元数据与首帧：
        // 以前一打开留言板就把两段视频整段往下拉（实测 4.5~6.5 MB），不看视频的访客也要付这笔流量。
        // 下一条仍然提前备好（只是不下正文），这样点「下一个」还是在点击手势内立刻切换、带声音播放。
        var viewerEngaged = false;

        function setStatus(message, type) {
            if (statusTimer) {
                window.clearTimeout(statusTimer);
                statusTimer = null;
            }
            status.textContent = message;
            status.classList.toggle('is-hidden', !message);
            status.classList.toggle('is-error', type === 'error');
            status.classList.toggle('is-notice', type === 'notice');
        }

        function setTransientStatus(message) {
            setStatus(message, 'notice');
            statusTimer = window.setTimeout(function () {
                statusTimer = null;
                if (status.textContent === message) {
                    setStatus('', '');
                }
            }, 2200);
        }

        function setVideoElementActive(player, isActive) {
            player.classList.toggle('is-active', isActive);
            player.controls = isActive;
            player.tabIndex = isActive ? 0 : -1;
            player.setAttribute('aria-hidden', isActive ? 'false' : 'true');
            if (isActive) {
                player.setAttribute('aria-label', '抖音博客版播放器');
            } else {
                player.removeAttribute('aria-label');
            }
        }

        function resetVideoElement(player) {
            player.pause();
            player.autoplay = false;
            player.loop = false;
            player.removeAttribute('src');
            player.load();
        }

        function clearVideo() {
            requestVersion += 1;
            prefetchVersion += 1;
            if (activeController) {
                activeController.abort();
                activeController = null;
            }
            if (prefetchController) {
                prefetchController.abort();
                prefetchController = null;
            }
            releasePreparedVideo(queuedVideo);
            queuedVideo = null;
            prefetchPending = false;
            prefetchFailed = false;
            advanceWhenReady = false;
            nextButton.disabled = true;
            resetVideoElement(primaryVideo);
            resetVideoElement(bufferVideo);
            video = primaryVideo;
            standbyVideo = bufferVideo;
            setVideoElementActive(primaryVideo, true);
            setVideoElementActive(bufferVideo, false);
            setStatus('', '');
        }

        function fetchVideoData(controller) {
            var options = {
                method: 'GET',
                cache: 'no-store',
                headers: {'Accept': 'application/json'}
            };
            if (controller) {
                options.signal = controller.signal;
            }

            return fetch(apiUrl, options)
                .then(function (response) {
                    if (!response.ok) {
                        throw new Error('HTTP ' + response.status);
                    }
                    return response.json();
                })
                .then(function (data) {
                    if (!data || Number(data.code) !== 200 || !data.video) {
                        throw new Error(data && data.msg ? data.msg : '视频地址不可用');
                    }
                    return data;
                });
        }

        function releasePreparedVideo(data) {
            if (data && data.player && data.player !== video) {
                resetVideoElement(data.player);
                data.player = null;
            }
        }

        function preloadVideoData(data, controller) {
            var target = standbyVideo;
            resetVideoElement(target);

            return new Promise(function (resolve, reject) {
                var settled = false;
                var timeoutId = null;

                function cleanup() {
                    target.removeEventListener('loadedmetadata', handleReady);
                    target.removeEventListener('loadeddata', handleReady);
                    target.removeEventListener('canplay', handleReady);
                    target.removeEventListener('error', handleError);
                    if (controller && controller.signal) {
                        controller.signal.removeEventListener('abort', handleAbort);
                    }
                    if (timeoutId) {
                        window.clearTimeout(timeoutId);
                    }
                }

                function settle(callback) {
                    if (settled) {
                        return;
                    }
                    settled = true;
                    cleanup();
                    callback();
                }

                function handleReady() {
                    settle(function () {
                        data.player = target;
                        resolve(data);
                    });
                }

                function handleError() {
                    settle(function () {
                        resetVideoElement(target);
                        reject(new Error('视频预加载失败'));
                    });
                }

                function handleTimeout() {
                    settle(function () {
                        resetVideoElement(target);
                        reject(new Error('视频预加载超时'));
                    });
                }

                function handleAbort() {
                    settle(function () {
                        resetVideoElement(target);
                        var error = new Error('视频预加载已取消');
                        error.name = 'AbortError';
                        reject(error);
                    });
                }

                target.addEventListener('loadedmetadata', handleReady);
                target.addEventListener('loadeddata', handleReady);
                target.addEventListener('canplay', handleReady);
                target.addEventListener('error', handleError);
                if (controller && controller.signal) {
                    if (controller.signal.aborted) {
                        handleAbort();
                        return;
                    }
                    controller.signal.addEventListener('abort', handleAbort);
                }

                // 浏览器原生媒体预加载只取播放所需分段，不再把整段视频复制成 Blob。
                // 访客还没开始看时只取元数据，开始看以后（见 play 事件）再放开。
                target.preload = viewerEngaged ? 'auto' : 'metadata';
                target.src = data.video;
                target.load();
                if (target.readyState >= 2) {
                    handleReady();
                    return;
                }

                timeoutId = window.setTimeout(handleTimeout, 12000);
            });
        }

        function playVideo() {
            var player = video;
            var playPromise = player.play();
            if (playPromise && typeof playPromise.catch === 'function') {
                playPromise.catch(function (error) {
                    if (player !== video) {
                        return;
                    }
                    if (error && error.name === 'NotAllowedError') {
                        player.muted = true;
                        var mutedPlayPromise = player.play();
                        if (mutedPlayPromise && typeof mutedPlayPromise.catch === 'function') {
                            mutedPlayPromise
                                .then(function () {
                                    if (player === video) {
                                        setTransientStatus('已静音播放，可在播放器中恢复声音');
                                    }
                                })
                                .catch(function () {
                                    if (player === video) {
                                        setTransientStatus('视频已切换，点击画面开始播放');
                                    }
                                });
                        }
                        return;
                    }
                    setTransientStatus('视频已切换，点击画面开始播放');
                });
            }
        }

        function applyVideo(data, shouldPlay) {
            if (data.player && data.player === standbyVideo) {
                var previousVideo = video;
                var previousMuted = previousVideo.muted;
                var previousVolume = previousVideo.volume;
                var previousPlaybackRate = previousVideo.playbackRate;
                previousVideo.pause();

                video = standbyVideo;
                standbyVideo = previousVideo;
                setVideoElementActive(video, true);
                setVideoElementActive(standbyVideo, false);
                video.muted = previousMuted;
                video.volume = previousVolume;
                video.playbackRate = previousPlaybackRate;
                data.player = null;
                resetVideoElement(standbyVideo);
            } else {
                video.src = data.video;
                video.load();
            }

            video.autoplay = shouldPlay;
            video.loop = !autoPlayEnabled;
            setStatus(video.readyState >= 2 ? '' : '正在准备视频', '');
            if (shouldPlay) {
                playVideo();
            }
        }

        function updateNextButton() {
            nextButton.disabled = !desktopQuery.matches;
            nextButton.classList.toggle('is-preparing', desktopQuery.matches && prefetchPending && !queuedVideo);
            nextButton.setAttribute('aria-busy', prefetchPending && !queuedVideo ? 'true' : 'false');
            if (advanceWhenReady && prefetchPending) {
                nextButton.textContent = '切换中…';
            } else if (prefetchPending && !queuedVideo) {
                nextButton.textContent = '准备中';
            } else if (prefetchFailed && !queuedVideo) {
                nextButton.textContent = '重试';
            } else {
                nextButton.textContent = '下一个';
            }
        }

        function prefetchNextVideo() {
            if (!desktopQuery.matches || prefetchPending || queuedVideo) {
                return;
            }

            var currentVersion = ++prefetchVersion;
            if (prefetchController) {
                prefetchController.abort();
            }
            releasePreparedVideo(queuedVideo);
            queuedVideo = null;
            prefetchPending = true;
            prefetchFailed = false;
            prefetchController = window.AbortController ? new AbortController() : null;
            updateNextButton();

            fetchVideoData(prefetchController)
                .then(function (data) {
                    if (currentVersion !== prefetchVersion || !desktopQuery.matches) {
                        return null;
                    }
                    return preloadVideoData(data, prefetchController);
                })
                .then(function (data) {
                    if (!data) {
                        return;
                    }
                    if (currentVersion !== prefetchVersion || !desktopQuery.matches) {
                        releasePreparedVideo(data);
                        return;
                    }
                    queuedVideo = data;
                    prefetchFailed = false;
                })
                .catch(function (error) {
                    if (error && error.name === 'AbortError') {
                        return;
                    }
                    if (currentVersion === prefetchVersion && desktopQuery.matches) {
                        prefetchFailed = true;
                    }
                    if (currentVersion === prefetchVersion
                        && desktopQuery.matches
                        && (!video.currentSrc || video.ended || advanceWhenReady)) {
                        setStatus('下一条暂时不可用，点击“下一个”重试', 'error');
                    }
                })
                .then(function () {
                    if (currentVersion !== prefetchVersion) {
                        return;
                    }
                    prefetchController = null;
                    prefetchPending = false;
                    updateNextButton();
                    if (advanceWhenReady && queuedVideo) {
                        playQueuedVideo();
                    }
                });
        }

        function playQueuedVideo() {
            if (!desktopQuery.matches) {
                return;
            }
            if (!queuedVideo) {
                advanceWhenReady = true;
                if (!video.currentSrc || video.ended) {
                    setStatus('下一条正在准备中', '');
                }
                prefetchNextVideo();
                updateNextButton();
                return;
            }

            var nextVideo = queuedVideo;
            queuedVideo = null;
            advanceWhenReady = false;
            prefetchFailed = false;
            updateNextButton();
            applyVideo(nextVideo, true);
            prefetchNextVideo();
        }

        function loadInitialVideo() {
            if (!desktopQuery.matches) {
                clearVideo();
                return;
            }

            var currentVersion = ++requestVersion;
            if (activeController) {
                activeController.abort();
            }
            activeController = window.AbortController ? new AbortController() : null;
            nextButton.disabled = true;
            setStatus('正在准备视频', '');

            fetchVideoData(activeController)
                .then(function (data) {
                    if (currentVersion !== requestVersion || !desktopQuery.matches) {
                        return;
                    }
                    applyVideo(data, false);
                    prefetchNextVideo();
                })
                .catch(function (error) {
                    if (error && error.name === 'AbortError') {
                        return;
                    }
                    if (currentVersion === requestVersion && desktopQuery.matches) {
                        setStatus('暂时无法加载，正在准备下一条', 'error');
                        prefetchNextVideo();
                    }
                })
                .then(function () {
                    if (currentVersion === requestVersion) {
                        activeController = null;
                    }
                });
        }

        function bindVideoEvents(player) {
            player.addEventListener('loadeddata', function () {
                if (player === video && desktopQuery.matches && player.currentSrc) {
                    setStatus('', '');
                }
            });

            player.addEventListener('play', function () {
                if (player === video && !viewerEngaged) {
                    viewerEngaged = true;
                    if (queuedVideo && queuedVideo.player) {
                        queuedVideo.player.preload = 'auto';
                    }
                }
            });

            player.addEventListener('playing', function () {
                if (player === video && desktopQuery.matches) {
                    setStatus('', '');
                }
            });

            player.addEventListener('error', function () {
                if (player === video && desktopQuery.matches && player.getAttribute('src')) {
                    setStatus('视频播放失败，点击“下一个”重试', 'error');
                }
            });

            player.addEventListener('ended', function () {
                if (player === video && autoPlayEnabled) {
                    playQueuedVideo();
                }
            });
        }

        bindVideoEvents(primaryVideo);
        bindVideoEvents(bufferVideo);

        autoButton.addEventListener('click', function () {
            autoPlayEnabled = !autoPlayEnabled;
            if (!autoPlayEnabled) {
                advanceWhenReady = false;
            }
            video.loop = !autoPlayEnabled;
            autoButton.setAttribute('aria-pressed', autoPlayEnabled ? 'true' : 'false');
            autoButton.setAttribute('aria-label', autoPlayEnabled ? '自动连播，当前开启' : '自动连播，当前关闭');
            autoButton.classList.toggle('is-active', autoPlayEnabled);
            if (!autoPlayEnabled && video.ended && video.currentSrc) {
                video.currentTime = 0;
                playVideo();
            }
        });

        nextButton.addEventListener('click', function () {
            viewerEngaged = true;
            playQueuedVideo();
        });

        function handleViewportChange(event) {
            if (event.matches) {
                loadInitialVideo();
            } else {
                clearVideo();
            }
        }

        if (desktopQuery.addEventListener) {
            desktopQuery.addEventListener('change', handleViewportChange);
        } else {
            desktopQuery.addListener(handleViewportChange);
        }

        if (desktopQuery.matches) {
            video.loop = !autoPlayEnabled;
            loadInitialVideo();
        } else {
            clearVideo();
        }
    })();
