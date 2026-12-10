/* 每日一句：页脚（#quote-en / #quote-cn / #quote-play-btn）和首页侧栏（#side-quote-*）两处。
   2026-10-09 从原来的页脚脚本、首页脚本两份合并：数据只取一次（首页原来页脚、侧栏各请求一遍 /api/daily-quote），
   取不到就用上次缓存在 localStorage 里的；英文朗读的地址也只取一次。两处的界面交互（展开、播放按钮状态）照旧各自处理。 */
(function (window, document) {
    'use strict';

    var quotePromise = null;
    var voicePromise = null;

    function readCache(key) {
        try {
            return window.localStorage.getItem(key);
        } catch (ignored) {
            return null;
        }
    }

    function writeCache(key, value) {
        try {
            window.localStorage.setItem(key, value);
        } catch (ignored) {
            // 存不了就只是下次没有兜底
        }
    }

    function fetchJson(url) {
        return fetch(url).then(function (response) {
            if (!response.ok) throw new Error(url + ' ' + response.status);
            return response.json();
        });
    }

    // 兑现为 {en, cn}；接口和缓存都没有时兑现为 null
    function loadQuote() {
        if (!quotePromise) {
            quotePromise = fetchJson('/api/daily-quote').then(function (data) {
                if (!data || !data.en || !data.cn) throw new Error('daily quote: invalid data');
                writeCache('dailyQuote', JSON.stringify({en: data.en, cn: data.cn}));
                writeCache('dailyQuoteDate', new Date().toDateString());
                return {en: data.en, cn: data.cn};
            }).catch(function (error) {
                console.error('Error fetching daily quote:', error);
                try {
                    var cached = JSON.parse(readCache('dailyQuote') || 'null');
                    if (cached && cached.en && cached.cn) return cached;
                } catch (ignored) {
                    // 缓存坏了当没有
                }
                return null;
            });
        }
        return quotePromise;
    }

    // 兑现为朗读音频地址；取不到时用上次缓存的，都没有兑现为空串。失败的结果不记住，下次点播放再试
    function loadVoiceUrl() {
        if (!voicePromise) {
            voicePromise = fetchJson('/api/daily-quote/voice').then(function (data) {
                if (!data || !data.voiceUrl) throw new Error('daily quote voice: no url');
                writeCache('dailyQuoteVoice', data.voiceUrl);
                return data.voiceUrl;
            }).catch(function (error) {
                console.warn('Error fetching voice data:', error);
                voicePromise = null;
                return readCache('dailyQuoteVoice') || '';
            });
        }
        return voicePromise;
    }

    // 页脚：点句子展开 / 收起，点别处收起；播放按钮在播放和暂停之间切换
    function setupFooter() {
        var quoteEn = document.getElementById('quote-en');
        var quoteCn = document.getElementById('quote-cn');
        if (!quoteEn || !quoteCn) return;
        var playBtn = document.getElementById('quote-play-btn');
        var playIcon = document.getElementById('quote-play-icon');
        var audioPlayer = null;
        var currentAudioUrl = null;
        var isPlaying = false;
        var isLoading = false;

        [quoteEn, quoteCn].forEach(function (item) {
            item.addEventListener('click', function (e) {
                e.stopPropagation();
                item.classList.toggle('expanded');
            });
        });
        document.addEventListener('click', function () {
            quoteEn.classList.remove('expanded');
            quoteCn.classList.remove('expanded');
        });

        function setLoading(loading) {
            isLoading = loading;
            if (playBtn) playBtn.disabled = loading;
        }

        function updatePlayButtonState(playing) {
            isPlaying = playing;
            if (!playBtn || !playIcon) return;
            playBtn.classList.toggle('playing', playing);
            playIcon.className = playing ? 'fas fa-pause' : 'fas fa-play';
            playBtn.title = playing ? '暂停播放' : '播放英文音频';
            playBtn.setAttribute('aria-label', playBtn.title);
        }

        function playAudio(url) {
            if (!url) {
                setLoading(false);
                return;
            }
            if (audioPlayer) {
                audioPlayer.pause();
                audioPlayer = null;
            }
            audioPlayer = new Audio(url);
            audioPlayer.addEventListener('ended', function () {
                updatePlayButtonState(false);
            });
            audioPlayer.addEventListener('error', function () {
                console.error('Audio playback error');
                updatePlayButtonState(false);
                setLoading(false);
            });
            audioPlayer.play().then(function () {
                currentAudioUrl = url;
                updatePlayButtonState(true);
                setLoading(false);
            }).catch(function (error) {
                console.error('Audio play failed:', error);
                updatePlayButtonState(false);
                setLoading(false);
            });
        }

        if (playBtn) {
            playBtn.addEventListener('click', function (e) {
                e.stopPropagation();
                if (isPlaying && audioPlayer) {
                    audioPlayer.pause();
                    updatePlayButtonState(false);
                    return;
                }
                if (isLoading) return;
                setLoading(true);
                loadVoiceUrl().then(playAudio);
            });
        }

        loadQuote().then(function (quote) {
            quoteEn.textContent = quote ? quote.en : 'The best time to plant a tree was 10 years ago. The second best time is now.';
            quoteCn.textContent = quote ? quote.cn : '种一棵树最好的时间是十年前，其次是现在。';
        });
    }

    // 首页侧栏：悬停 / 点按展开；播放按钮带加载中状态
    function setupSide() {
        var quoteEn = document.getElementById('side-quote-en');
        var quoteCn = document.getElementById('side-quote-cn');
        var playBtn = document.getElementById('side-quote-play-btn');
        var playIcon = document.getElementById('side-quote-play-icon');
        var audio = null;

        if (quoteEn && quoteCn) {
            [quoteEn, quoteCn].forEach(function (item) {
                item.addEventListener('click', function () {
                    item.classList.toggle('expanded');
                });
                item.addEventListener('mouseenter', function () {
                    item.classList.add('expanded');
                });
                item.addEventListener('mouseleave', function () {
                    item.classList.remove('expanded');
                });
            });
            loadQuote().then(function (quote) {
                quoteEn.textContent = quote ? quote.en : 'The best time to plant a tree was 10 years ago.';
                quoteCn.textContent = quote ? quote.cn : '种一棵树最好的时间是十年前，其次是现在。';
            });
        }

        if (!playBtn) return;
        playBtn.addEventListener('click', function (event) {
            event.preventDefault();
            event.stopPropagation();
            if (audio && !audio.paused) {
                audio.pause();
                playBtn.classList.remove('is-playing');
                if (playIcon) playIcon.className = 'fa fa-play';
                return;
            }
            playBtn.classList.add('is-loading');
            loadVoiceUrl().then(function (url) {
                if (!url) return;
                audio = new Audio(url);
                audio.addEventListener('ended', function () {
                    playBtn.classList.remove('is-playing');
                    if (playIcon) playIcon.className = 'fa fa-play';
                });
                audio.play();
                playBtn.classList.add('is-playing');
                if (playIcon) playIcon.className = 'fa fa-pause';
            }).finally(function () {
                playBtn.classList.remove('is-loading');
            });
        });
    }

    function setup() {
        setupFooter();
        setupSide();
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', setup);
    } else {
        setup();
    }
})(window, document);
