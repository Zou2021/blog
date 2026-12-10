(function () {
    "use strict";

    /**
     * 博客音乐播放器。
     *
     * <p>播放列表来自 /api/music/playlist，由后台维护。列表为空时整个组件不渲染，
     * 不会在页面上留下一个点不动的按钮。</p>
     *
     * <p>翻页不保留播放状态：本站每次跳转都是整页重载，音频随页面一起没掉。
     * 只把播放模式、音量和上次选中的曲目记在 localStorage 里——那是偏好，
     * 不是播放状态。每个页面都从收起、暂停开始，不会自己出声也不会自己展开。</p>
     */

    var STORE_KEY = "blog-music-state";
    var MODES = ["order", "shuffle", "single"];
    var MODE_LABEL = {order: "顺序播放", shuffle: "随机播放", single: "单曲循环"};
    var MODE_ICON = {order: "fa-retweet", shuffle: "fa-random", single: "fa-repeat"};

    var state = {
        index: 0,
        mode: "order",
        volume: 0.8
    };
    var tracks = [];
    var audio = null;
    var root = null;
    var el = {};
    var shuffleBag = [];
    var seeking = false;
    /** 用户是否真的要求在放。预加载失败不等于"该换下一首"。 */
    var wantPlaying = false;
    /** 连续失败计数，全列表都放不出来时停下，别无限跳。 */
    var consecutiveErrors = 0;


    function readState() {
        try {
            var raw = window.localStorage.getItem(STORE_KEY);
            if (!raw) return;
            var saved = JSON.parse(raw);
            if (saved && typeof saved === "object") {
                if (typeof saved.index === "number") state.index = saved.index;
                if (MODES.indexOf(saved.mode) >= 0) state.mode = saved.mode;
                if (typeof saved.volume === "number") state.volume = saved.volume;
            }
        } catch (ignored) {
            // 隐私模式 / 禁用站点数据时读不到，用默认值即可
        }
    }

    function writeState() {
        try {
            window.localStorage.setItem(STORE_KEY, JSON.stringify(state));
        } catch (ignored) {
            // 同上，存不进去不影响播放
        }
    }

    function escapeHtml(value) {
        return String(value == null ? "" : value)
            .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;").replace(/'/g, "&#39;");
    }

    function formatTime(seconds) {
        if (!isFinite(seconds) || seconds < 0) return "0:00";
        var total = Math.floor(seconds);
        var minutes = Math.floor(total / 60);
        var rest = total % 60;
        return minutes + ":" + (rest < 10 ? "0" : "") + rest;
    }

    function currentTrack() {
        return tracks[state.index] || tracks[0];
    }

    function build() {
        root = document.createElement("div");
        root.className = "blog-music";
        root.setAttribute("aria-label", "音乐播放器");
        root.innerHTML =
            '<button type="button" class="blog-music-bubble" aria-label="打开音乐播放器">' +
            '<i class="fa fa-music" aria-hidden="true"></i></button>' +
            '<div class="blog-music-panel" role="region" aria-label="音乐播放器">' +
            '  <div class="blog-music-head">' +
            '    <span class="blog-music-cover"><i class="fa fa-music" aria-hidden="true"></i></span>' +
            '    <span class="blog-music-meta">' +
            '      <p class="blog-music-title"></p>' +
            '      <p class="blog-music-artist"></p>' +
            '    </span>' +
            '    <button type="button" class="blog-music-close" aria-label="收起播放器">' +
            '      <i class="fa fa-times" aria-hidden="true"></i></button>' +
            '  </div>' +
            '  <div class="blog-music-progress">' +
            '    <span class="blog-music-time blog-music-current">0:00</span>' +
            '    <div class="blog-music-bar" role="slider" tabindex="0" aria-label="播放进度"' +
            '         aria-valuemin="0" aria-valuemax="100" aria-valuenow="0">' +
            '      <span class="blog-music-bar-played"></span>' +
            '    </div>' +
            '    <span class="blog-music-time blog-music-duration">0:00</span>' +
            '  </div>' +
            '  <div class="blog-music-controls">' +
            '    <button type="button" class="blog-music-btn blog-music-mode"></button>' +
            '    <button type="button" class="blog-music-btn blog-music-prev" aria-label="上一首">' +
            '      <i class="fa fa-step-backward" aria-hidden="true"></i></button>' +
            '    <button type="button" class="blog-music-btn blog-music-play" aria-label="播放">' +
            '      <i class="fa fa-play" aria-hidden="true"></i></button>' +
            '    <button type="button" class="blog-music-btn blog-music-next" aria-label="下一首">' +
            '      <i class="fa fa-step-forward" aria-hidden="true"></i></button>' +
            '    <button type="button" class="blog-music-btn blog-music-toggle-list" aria-label="播放列表">' +
            '      <i class="fa fa-list-ul" aria-hidden="true"></i></button>' +
            '  </div>' +
            '  <div class="blog-music-list" role="list"></div>' +
            '</div>';
        document.body.appendChild(root);

        el.bubble = root.querySelector(".blog-music-bubble");
        el.panel = root.querySelector(".blog-music-panel");
        el.cover = root.querySelector(".blog-music-cover");
        el.title = root.querySelector(".blog-music-title");
        el.artist = root.querySelector(".blog-music-artist");
        el.close = root.querySelector(".blog-music-close");
        el.current = root.querySelector(".blog-music-current");
        el.duration = root.querySelector(".blog-music-duration");
        el.bar = root.querySelector(".blog-music-bar");
        el.played = root.querySelector(".blog-music-bar-played");
        el.mode = root.querySelector(".blog-music-mode");
        el.prev = root.querySelector(".blog-music-prev");
        el.play = root.querySelector(".blog-music-play");
        el.next = root.querySelector(".blog-music-next");
        el.listToggle = root.querySelector(".blog-music-toggle-list");
        el.list = root.querySelector(".blog-music-list");
    }

    function renderList() {
        var html = "";
        for (var i = 0; i < tracks.length; i++) {
            var track = tracks[i];
            html += '<button type="button" role="listitem" class="blog-music-item' +
                (i === state.index ? " is-current" : "") + '" data-index="' + i + '">' +
                '<span class="blog-music-index">' + (i + 1) + '</span>' +
                '<span class="blog-music-item-name">' + escapeHtml(track.title) + '</span>' +
                '<span class="blog-music-item-artist">' + escapeHtml(track.artist || "") + '</span>' +
                '</button>';
        }
        el.list.innerHTML = html;
    }

    /**
     * 网易云封面原图动辄 3000px、好几 MB，播放器里只显示 46~52px。
     * 它的图床支持 ?param=宽y高 实时缩放（3000px 的 7 MB 原图缩到 160px 只有 20 KB 左右），
     * 别的来源不认识这个参数，原样返回。
     */
    function coverUrl(url, size) {
        if (!url || !/^https?:\/\/p\d+\.music\.126\.net\//.test(url)) {
            return url;
        }
        return url.split("?")[0] + "?param=" + size + "y" + size;
    }

    // 封面最大显示 52px：按像素密度取 60 / 120 / 160 三档。以前一律 160（约 36 KB），每个页面都要下
    var COVER_SIZE = (window.devicePixelRatio || 1) > 2 ? 160 : ((window.devicePixelRatio || 1) > 1 ? 120 : 60);

    function revealCover(box) {
        var img = box.querySelector("img");
        if (!img) return;
        if (img.complete && img.naturalWidth) {
            img.classList.add("is-loaded");
            return;
        }
        img.addEventListener("load", function () { img.classList.add("is-loaded"); });
        img.addEventListener("error", function () { if (img.parentNode) img.parentNode.removeChild(img); });
    }

    function renderTrack() {
        var track = currentTrack();
        if (!track) return;

        el.title.textContent = track.title || "";
        el.title.setAttribute("title", track.title || "");
        el.artist.textContent = track.artist || "未知艺人";
        el.artist.setAttribute("title", track.artist || "");

        // 音符常驻在底下，封面下载完再淡入盖上：以前封面没到时悬浮按钮是个空白圆圈，下载失败就一直空着
        var cover = '<i class="fa fa-music" aria-hidden="true"></i>' + (track.cover
            ? '<img src="' + escapeHtml(coverUrl(track.cover, COVER_SIZE)) + '" alt="" width="52" height="52">' : '');
        el.cover.innerHTML = cover;
        el.bubble.innerHTML = cover;
        revealCover(el.cover);
        revealCover(el.bubble);
        el.bubble.setAttribute("aria-label", "打开音乐播放器：" + (track.title || ""));

        el.duration.textContent = track.duration ? formatTime(track.duration) : "0:00";

        var items = el.list.querySelectorAll(".blog-music-item");
        for (var i = 0; i < items.length; i++) {
            items[i].classList.toggle("is-current", i === state.index);
        }

        publishMediaSession(track);
    }

    /**
     * 把曲目信息交给系统媒体面板，顺带接管耳机/键盘的上一首下一首。
     *
     * <p>跨页是靠重新加载后续播实现的，系统面板能一直显示正在放什么，
     * 少一点"页面一跳就断了"的感觉。不支持的浏览器直接跳过。</p>
     */
    function publishMediaSession(track) {
        if (!("mediaSession" in navigator) || !window.MediaMetadata) {
            return;
        }
        try {
            navigator.mediaSession.metadata = new window.MediaMetadata({
                title: track.title || "",
                artist: track.artist || "",
                album: track.album || "",
                artwork: track.cover ? [{src: coverUrl(track.cover, 512), sizes: "512x512", type: "image/jpeg"}] : []
            });
            navigator.mediaSession.setActionHandler("play", function () { play(); });
            navigator.mediaSession.setActionHandler("pause", function () { audio.pause(); });
            navigator.mediaSession.setActionHandler("previoustrack", function () { goPrev(); });
            navigator.mediaSession.setActionHandler("nexttrack", function () { goNext(true); });
        } catch (ignored) {
            // 个别浏览器对 setActionHandler 的支持不全，忽略即可
        }
    }

    function renderMode() {
        el.mode.innerHTML = '<i class="fa ' + MODE_ICON[state.mode] + '" aria-hidden="true"></i>';
        el.mode.setAttribute("aria-label", MODE_LABEL[state.mode]);
        el.mode.setAttribute("title", MODE_LABEL[state.mode]);
        el.mode.classList.toggle("is-active", state.mode !== "order");
    }

    function renderPlaying(playing) {
        root.classList.toggle("is-playing", playing);
        el.play.innerHTML = '<i class="fa ' + (playing ? "fa-pause" : "fa-play") + '" aria-hidden="true"></i>';
        el.play.setAttribute("aria-label", playing ? "暂停" : "播放");
    }

    function load(index, autoplay) {
        if (!tracks.length) return;
        state.index = (index + tracks.length) % tracks.length;
        var track = currentTrack();
        // 只换 src：换 src 本身就会重置播放器，而 preload="none" 下浏览器要等 play() 才去取音频。
        // 再显式调 audio.load() 的话，Chrome 会无视 preload="none" 立刻去取（实测）。
        audio.src = track.url;
        renderTrack();
        writeState();
        if (autoplay) {
            play();
        }
    }

    function play() {
        wantPlaying = true;
        var promise = audio.play();
        if (promise && typeof promise.catch === "function") {
            // 自动播放被拦、或音频地址失效时不要抛到控制台外
            promise.catch(function () {
                wantPlaying = false;
                renderPlaying(false);
            });
        }
    }

    /** 随机模式下不重复地走完一轮再开新的一轮，避免连着放同一首。 */
    function nextShuffleIndex() {
        if (!shuffleBag.length) {
            for (var i = 0; i < tracks.length; i++) {
                if (i !== state.index) shuffleBag.push(i);
            }
            if (!shuffleBag.length) shuffleBag.push(state.index);
            for (var j = shuffleBag.length - 1; j > 0; j--) {
                var k = Math.floor(Math.random() * (j + 1));
                var tmp = shuffleBag[j];
                shuffleBag[j] = shuffleBag[k];
                shuffleBag[k] = tmp;
            }
        }
        return shuffleBag.pop();
    }

    function goNext(userTriggered) {
        if (state.mode === "shuffle") {
            load(nextShuffleIndex(), true);
            return;
        }
        if (state.mode === "single" && !userTriggered) {
            audio.currentTime = 0;
            play();
            return;
        }
        load(state.index + 1, true);
    }

    function goPrev() {
        if (state.mode === "shuffle") {
            load(nextShuffleIndex(), true);
            return;
        }
        load(state.index - 1, true);
    }

    function seekFromEvent(event) {
        var rect = el.bar.getBoundingClientRect();
        var point = (event.touches && event.touches[0] ? event.touches[0].clientX : event.clientX);
        var ratio = rect.width ? (point - rect.left) / rect.width : 0;
        ratio = Math.min(1, Math.max(0, ratio));
        if (isFinite(audio.duration) && audio.duration > 0) {
            audio.currentTime = ratio * audio.duration;
        }
    }

    function setOpen(open) {
        root.classList.toggle("is-open", open);
        if (open) {
            el.play.focus({preventScroll: true});
        }
    }

    function bind() {
        el.bubble.addEventListener("click", function () { setOpen(true); });
        el.close.addEventListener("click", function () { setOpen(false); });

        el.play.addEventListener("click", function () {
            if (audio.paused) { play(); } else { wantPlaying = false; audio.pause(); }
        });
        el.prev.addEventListener("click", function () { goPrev(); });
        el.next.addEventListener("click", function () { goNext(true); });

        el.mode.addEventListener("click", function () {
            state.mode = MODES[(MODES.indexOf(state.mode) + 1) % MODES.length];
            shuffleBag = [];
            renderMode();
            writeState();
        });

        el.listToggle.addEventListener("click", function () {
            var open = !root.classList.contains("is-list-open");
            root.classList.toggle("is-list-open", open);
            el.listToggle.classList.toggle("is-active", open);
        });

        el.list.addEventListener("click", function (event) {
            var item = event.target.closest ? event.target.closest(".blog-music-item") : null;
            if (!item) return;
            load(parseInt(item.getAttribute("data-index"), 10), true);
        });

        el.bar.addEventListener("mousedown", function (event) {
            seeking = true;
            seekFromEvent(event);
        });
        document.addEventListener("mousemove", function (event) {
            if (seeking) seekFromEvent(event);
        });
        document.addEventListener("mouseup", function () { seeking = false; });
        el.bar.addEventListener("touchstart", function (event) {
            seekFromEvent(event);
        }, {passive: true});

        el.bar.addEventListener("keydown", function (event) {
            if (!isFinite(audio.duration) || audio.duration <= 0) return;
            if (event.key === "ArrowRight") {
                audio.currentTime = Math.min(audio.duration, audio.currentTime + 5);
                event.preventDefault();
            } else if (event.key === "ArrowLeft") {
                audio.currentTime = Math.max(0, audio.currentTime - 5);
                event.preventDefault();
            }
        });

        audio.addEventListener("play", function () {
            consecutiveErrors = 0;
            renderPlaying(true);
        });
        audio.addEventListener("pause", function () {
            wantPlaying = false;
            renderPlaying(false);
        });
        audio.addEventListener("ended", function () { goNext(false); });
        audio.addEventListener("error", function () {
            renderPlaying(false);
            // 只有用户确实要求在放的时候才跳下一首。没人点播放时的加载失败（例如切歌只换了 src）
            // 也会触发 error，那时候自动往下走等于没人点就自己响起来了
            if (!wantPlaying || tracks.length < 2) {
                return;
            }
            consecutiveErrors += 1;
            if (consecutiveErrors >= tracks.length) {
                // 整张列表都取不到，多半是网络或外链集体失效，停下别空转。
                // 网易云外链只对中国大陆网络放行，境外访客（含开着代理的）会整张失败，
                // 告诉他原因，别让人以为播放器坏了
                wantPlaying = false;
                consecutiveErrors = 0;
                el.artist.textContent = "当前网络放不了（网易云外链仅限国内网络）";
                return;
            }
            window.setTimeout(function () { goNext(false); }, 600);
        });
        audio.addEventListener("loadedmetadata", function () {
            el.duration.textContent = formatTime(audio.duration);
        });
        audio.addEventListener("timeupdate", function () {
            var ratio = (isFinite(audio.duration) && audio.duration > 0)
                ? (audio.currentTime / audio.duration) : 0;
            el.played.style.width = (ratio * 100).toFixed(2) + "%";
            el.current.textContent = formatTime(audio.currentTime);
            el.bar.setAttribute("aria-valuenow", Math.round(ratio * 100));
        });

    }

    function start(list) {
        tracks = list;
        readState();
        if (state.index >= tracks.length) state.index = 0;

        audio = new Audio();
        // 绝大多数访客不会点播放，别在每个页面都去取一次音频：时长用接口里的 duration 显示，
        // 点了播放再加载。境外网络下网易云外链一律 302 到 404，预取只会白白多一个失败请求。
        audio.preload = "none";
        audio.volume = Math.min(1, Math.max(0, state.volume));

        build();
        bind();
        renderList();
        renderMode();
        renderPlaying(false);
        load(state.index, false);
    }

    function init() {
        if (document.querySelector(".blog-music")) return;
        fetch("/api/music/playlist", {credentials: "same-origin"})
            .then(function (response) { return response.ok ? response.json() : []; })
            .then(function (list) {
                if (!Array.isArray(list) || !list.length) return;   // 没配曲目就不渲染
                start(list);
            })
            .catch(function () {
                // 接口挂了就当没有播放器，不打扰页面
            });
    }

    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", init);
    } else {
        init();
    }
}());

/*
 * 手机上的悬浮按钮（左下音乐）往下读时收到屏幕外，往上滚、回到顶部或到底时再出现。
 * 以前它们一直压着正文、代码和表情面板（10-08 用户确认要改）。
 * html.floats-tucked 只管收起时不可点；位移和淡出用 Web Animations 的 translate 做——这几个按钮在各主题里
 * 各有自己的 transition / transform（返回顶部的显隐动画），CSS 里再写一条 transition 会把它们覆盖掉。
 * 收起的动画 fill: forwards 停在屏幕外；弹出时先取消它，再从屏幕外播回 CSS 原本的状态（不留 fill，不和按钮自己的显隐打架）。
 * 窄屏是 body 自己滚动（见 blog-scroll-container-varies），scroll 事件不冒泡，在 document 捕获阶段统一收。
 * 打开着的东西不收：音乐面板展开；打开表情 / 表情包面板或在写留言时一律收起，让出面板。
 */
(function () {
    "use strict";
    if (!window.matchMedia) return;
    var narrow = window.matchMedia("(max-width: 767px)");
    var root = document.documentElement;
    var homeCover = document.querySelector(".ff-banner.is-home");
    if (homeCover && "IntersectionObserver" in window) {
        // 封面还占据主要视野时让出空间，进入文章列表后恢复播放器。
        root.classList.add("blog-music-cover-in-view");
        var coverObserver = new IntersectionObserver(function (entries) {
            root.classList.toggle("blog-music-cover-in-view", entries[0].intersectionRatio > 0.25);
        }, {threshold: 0.25});
        coverObserver.observe(homeCover);
        return;
    }
    var lastY = null;
    var ticking = false;
    var THRESHOLD = 6;

    function scrollY() {
        var se = document.scrollingElement || root;
        return Math.max(se.scrollTop || 0, document.body ? document.body.scrollTop || 0 : 0);
    }

    function scrollMax() {
        var se = document.scrollingElement || root;
        var body = document.body;
        var viaRoot = se.scrollHeight - se.clientHeight;
        var viaBody = body ? body.scrollHeight - body.clientHeight : 0;
        return Math.max(viaRoot, viaBody);
    }

    function pinnedOpen() {
        return !!document.querySelector(".blog-music.is-open");
    }

    function composing() {
        if (document.querySelector("#emoji-panel.active, .emoji-trigger[aria-expanded=\"true\"], .comment-sticker-trigger[aria-expanded=\"true\"]")) {
            return true;
        }
        var active = document.activeElement;
        return !!(active && active.closest && active.closest("#comment-editable, .comment-input-div, .comment-form textarea, .comment-form input"));
    }

    var tuckedNow = false;
    var held = [];
    var reduced = window.matchMedia("(prefers-reduced-motion: reduce)");

    function floats() {
        return Array.from(document.querySelectorAll(".blog-music"), function (music) {
            return [music, "-140% 0"];
        });
    }

    function set(tucked) {
        if (tucked === tuckedNow) return;
        tuckedNow = tucked;
        root.classList.toggle("floats-tucked", tucked);
        var duration = reduced.matches ? 0 : 280;
        held.forEach(function (animation) { animation.cancel(); });
        held = [];
        floats().forEach(function (pair) {
            var el = pair[0], away = pair[1];
            if (typeof el.animate !== "function") return;
            if (tucked) {
                held.push(el.animate([
                    {translate: "0 0", opacity: getComputedStyle(el).opacity},
                    {translate: away, opacity: 0}
                ], {duration: duration, easing: "ease", fill: "forwards"}));
            } else {
                el.animate([
                    {translate: away, opacity: 0},
                    {translate: "0 0", opacity: getComputedStyle(el).opacity}
                ], {duration: duration, easing: "ease"});
            }
        });
    }

    function update() {
        ticking = false;
        if (!narrow.matches || pinnedOpen()) {
            set(false);
            lastY = scrollY();
            return;
        }
        if (composing()) {
            set(true);
            return;
        }
        var y = scrollY();
        if (lastY === null) {
            lastY = y;
            return;
        }
        var delta = y - lastY;
        if (y < 160 || y > scrollMax() - 80) {
            set(false);
        } else if (delta > THRESHOLD) {
            set(true);
        } else if (delta < -THRESHOLD) {
            set(false);
        } else {
            return;
        }
        lastY = y;
    }

    function schedule() {
        if (ticking) return;
        ticking = true;
        window.requestAnimationFrame(update);
    }

    document.addEventListener("scroll", schedule, {capture: true, passive: true});
    document.addEventListener("focusin", schedule, true);
    document.addEventListener("focusout", function () { window.setTimeout(schedule, 0); }, true);
    document.addEventListener("click", function () { window.setTimeout(schedule, 0); }, true);
    if (narrow.addEventListener) {
        narrow.addEventListener("change", schedule);
    }
}());
