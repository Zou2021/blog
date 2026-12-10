/* Session recovery is shared by every admin page; destinations remain tab-specific. */
(function (window, document, $) {
    'use strict';
    var loginPage = /^\/admin\/login\/?$/.test(window.location.pathname);
    var redirecting = false, checking = false, lastCheck = Date.now();
    var nativeFetch = window.fetch;

    function safeTarget(value) {
        if (typeof value !== 'string' || value.length > 4096 || /[\x00-\x20\x7f\\]/.test(value)
            || !/^\/admin(?:\/|\?|#|$)/.test(value)) return '/admin/index';
        try {
            var url = new URL(value, window.location.origin);
            if (url.origin !== window.location.origin || !/^\/admin(?:\/|$)/.test(url.pathname)
                || url.pathname !== value.split(/[?#]/)[0] || /%|;|\/\//.test(url.pathname)
                || /^\/admin\/(login|getLogin|exitLogon)\/?$/i.test(url.pathname)) return '/admin/index';
            return url.pathname + url.search + url.hash;
        } catch (ignored) { return '/admin/index'; }
    }

    function requireLogin() {
        if (loginPage || redirecting) return;
        var url = '/admin/login?returnTo=' + encodeURIComponent(safeTarget(
            window.location.pathname + window.location.search + window.location.hash));
        // An expired session must not discard an article that is still being written.
        if (window.AdminEditorForm && window.AdminEditorForm.hasUnsavedChanges()) {
            if (!document.getElementById('adminSessionNotice')) {
                var notice = document.createElement('p');
                notice.id = 'adminSessionNotice'; notice.className = 'admin-session-notice';
                notice.setAttribute('role', 'alert');
                notice.appendChild(document.createTextNode('登录已失效，当前内容已保留。'));
                var link = document.createElement('a');
                link.href = url; link.target = '_blank'; link.rel = 'noopener';
                link.textContent = '重新登录'; notice.appendChild(link);
                var content = document.querySelector('.app-content') || document.body;
                content.insertBefore(notice, content.firstChild);
            }
            return;
        }
        redirecting = true;
        window.location.replace(url);
    }

    function isExpired(response) {
        return response && response.status === 401 && response.headers.get('X-Admin-Login-Required') === '1';
    }

    function isAdminRequest(input) {
        try {
            var url = new URL(input && input.url ? input.url : String(input), window.location.href);
            return url.origin === window.location.origin && /^\/admin(?:\/|$)/.test(url.pathname);
        } catch (ignored) { return false; }
    }

    if (nativeFetch) {
        window.fetch = function () {
            var adminRequest = isAdminRequest(arguments[0]);
            return nativeFetch.apply(window, arguments).then(function (response) {
                if (adminRequest && isExpired(response)) requireLogin();
                return response;
            });
        };
    }
    if ($) $(document).ajaxError(function (event, xhr, settings) {
        if (isAdminRequest(settings.url) && xhr.status === 401 && xhr.getResponseHeader('X-Admin-Login-Required') === '1') requireLogin();
    });

    function checkSession(force) {
        if (loginPage || !nativeFetch || checking || redirecting || document.visibilityState === 'hidden'
            || (!force && Date.now() - lastCheck < 60000 && !document.getElementById('adminSessionNotice'))) return;
        checking = true; lastCheck = Date.now();
        nativeFetch.call(window, '/admin/session/status', {
            credentials: 'same-origin', cache: 'no-store', headers: {'Accept': 'application/json'}
        }).then(function (response) {
            if (isExpired(response)) { requireLogin(); return null; }
            return response.ok ? response.json() : null;
        }).then(function (data) {
            if (!data || !data.flag) return;
            var notice = document.getElementById('adminSessionNotice');
            if (notice) notice.remove();
            if (data.data && data.data.csrfToken) {
                window.blogCsrfToken = data.data.csrfToken;
                document.querySelectorAll('input[name="_csrf"]').forEach(function (input) { input.value = window.blogCsrfToken; });
            }
        }).catch(function () { /* A network failure is not proof that a session expired. */ })
            .then(function () { checking = false; });
    }

    function loginComplete(target) {
        if (redirecting) return;
        redirecting = true;
        try { window.sessionStorage.setItem('admin-login-arrival', '1'); } catch (ignored) { }
        document.body.classList.add('admin-auth-leaving');
        var reduceMotion = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
        window.setTimeout(function () { window.location.replace(safeTarget(target)); }, reduceMotion ? 0 : 120);
    }

    window.AdminSession = {safeTarget: safeTarget, loginComplete: loginComplete, requireLogin: requireLogin};
    document.addEventListener('visibilitychange', function () { checkSession(false); });
    window.addEventListener('focus', function () { checkSession(false); });
    window.addEventListener('pageshow', function (event) {
        redirecting = false; document.body.classList.remove('admin-auth-leaving');
        if (event.persisted) checkSession(true);
    });
    if (!loginPage) {
        try {
            if (window.sessionStorage.getItem('admin-login-arrival') === '1') {
                window.sessionStorage.removeItem('admin-login-arrival');
                document.body.classList.add('admin-login-arrived');
            }
        } catch (ignored) { }
    }
}(window, document, window.jQuery));
