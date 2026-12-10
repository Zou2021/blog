(function (window, document) {
    'use strict';
    function fallback(text) {
        return new Promise(function (resolve, reject) {
            var focus = document.activeElement;
            var area = document.createElement('textarea');
            area.value = text; area.setAttribute('readonly', '');
            area.style.position = 'fixed'; area.style.opacity = '0';
            document.body.appendChild(area); area.select();
            var ok = false;
            try { ok = document.execCommand('copy'); } catch (ignored) { ok = false; }
            document.body.removeChild(area);
            if (focus && focus.isConnected) focus.focus({preventScroll: true});
            if (ok) resolve(); else reject(new Error('copy failed'));
        });
    }
    window.AdminClipboard = {
        copy: function (text) {
            if (navigator.clipboard && window.isSecureContext) {
                return navigator.clipboard.writeText(text).catch(function () { return fallback(text); });
            }
            return fallback(text);
        }
    };
}(window, document));
