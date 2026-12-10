/* The visual experience is ready even if optional audio is unavailable. */
(function () {
    'use strict';
    window.BlogFireworks = {
        start: function (initialize, loadAudio) {
            var started = false;
            var timeout = window.setTimeout(startOnce, 1200);
            function startOnce() {
                if (started) return;
                started = true;
                window.clearTimeout(timeout);
                initialize();
            }
            Promise.resolve().then(loadAudio).then(startOnce, startOnce);
        }
    };
})();
