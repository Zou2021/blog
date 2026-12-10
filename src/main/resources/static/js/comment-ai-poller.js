/* Polling is a view of durable server work. Stopping a page never sends a task cancellation. */
(function (root, factory) {
    if (typeof module === 'object' && module.exports) module.exports = factory();
    else root.CommentAiPolling = factory();
})(typeof window !== 'undefined' ? window : this, function () {
    'use strict';
    function create(options) {
        const jobs = new Map();
        const now = options.now || Date.now;
        const later = options.later || setTimeout;
        const cancel = options.cancel || clearTimeout;
        const key = 'blog:pending-comment-ai:v1:' + options.page;
        const retention = 24 * 60 * 60 * 1000;
        function records() {
            try {
                const value = JSON.parse(options.storage.getItem(key) || '[]');
                return Array.isArray(value) ? value.filter(x => x && Number.isSafeInteger(x.id) && x.id > 0
                    && Number.isFinite(x.created) && now() - x.created >= 0 && now() - x.created < retention).slice(-10) : [];
            } catch (_) { return []; }
        }
        function store(value) { try { options.storage.setItem(key, JSON.stringify(value)); } catch (_) {} }
        function forget(id) { store(records().filter(x => x.id !== id)); }
        function start(id, attempts, restored) {
            id = Number(id);
            if (!Number.isSafeInteger(id) || id <= 0 || jobs.has(id)) return;
            const saved = records();
            let record = saved.find(x => x.id === id);
            if (!record) { record = {id: id, created: now()}; store(saved.concat(record).slice(-10)); }
            const state = {timer: null, request: null, finished: false, attempts: 0, background: !!restored};
            jobs.set(id, state);
            function emit(event, value) { if (typeof options[event] === 'function') options[event](value, id, state.background); }
            function stop(remove) {
                if (state.finished) return;
                state.finished = true;
                if (state.timer !== null) cancel(state.timer);
                if (state.request && state.request.readyState !== 4) state.request.abort();
                jobs.delete(id);
                if (remove) forget(id);
            }
            function background(response) {
                if (state.background) return;
                state.background = true;
                emit('onBackground', response);
            }
            function next() {
                if (state.finished) return;
                if (now() - record.created >= retention) { stop(true); emit('onExpired'); return; }
                state.timer = later(poll, state.background ? 10000 : 2000);
            }
            function poll() {
                if (state.finished || state.request) return;
                state.timer = null;
                state.attempts++;
                state.request = options.request(id, function (response) {
                    if (state.finished || !response) return;
                    const status = Number(response.status);
                    if ((status === 3 && response.aiReply && response.aiReply.id)
                            || ([1, 2, 3].includes(status) && response.needAiReply === false)) {
                        stop(true); emit('onComplete', response);
                    } else if ([4, 5, 6].includes(status)) {
                        stop(true); emit('onFailure', response);
                    } else {
                        if (!state.background) emit('onWaiting', response);
                        if (state.attempts >= attempts) background(response);
                    }
                }, function (xhr, status) {
                    if (state.finished || status === 'abort') return;
                    if (xhr && xhr.status === 404) { stop(true); emit('onMissing'); }
                    else if (state.attempts >= attempts) background();
                }, function () {
                    state.request = null;
                    next();
                });
            }
            next();
            return function detach() { stop(false); };
        }
        function restore() { records().forEach(x => start(x.id, 0, true)); }
        return {start: start, restore: restore, pending: records};
    }
    return {create: create};
});
