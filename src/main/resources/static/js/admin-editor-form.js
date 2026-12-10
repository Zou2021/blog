/* Shared asynchronous save flow for article and independent-page editors. */
(function (window, document, $) {
    'use strict';
    var form, baseline, busy = false, saved = false, status, locks = [], readOnly;
    function editor() { return window.simplemde; }
    function snapshot(markdown) {
        var fields = Array.from(form.elements).filter(function (field) {
            return field.name && field.type !== 'hidden' && !field.closest('.CodeMirror')
                && !/^(button|submit|reset)$/.test(field.type);
        }).map(function (field) {
            var value = field.multiple ? Array.from(field.selectedOptions).map(function (o) { return o.value; })
                : /^(checkbox|radio)$/.test(field.type) ? (field.checked ? field.value : null) : field.value;
            return [field.name, value];
        });
        return JSON.stringify({fields: fields, markdown: markdown});
    }
    function dirty() { return !saved && editor() && snapshot(editor().value()) !== baseline; }
    function notice(message, state) {
        status.textContent = message;
        status.setAttribute('data-state', state);
    }
    function update() {
        if (!busy && !saved) { var changed = dirty(); notice(changed ? '有未保存的修改' : '修改后请保存草稿或发布', changed ? 'dirty' : 'clean'); }
    }
    function lock() {
        locks = Array.from(form.elements).map(function (field) { var state = [field, field.disabled]; field.disabled = true; return state; });
        readOnly = editor().codemirror.getOption('readOnly');
        editor().codemirror.setOption('readOnly', true);
        form.setAttribute('aria-busy', 'true');
    }
    function unlock() {
        locks.forEach(function (item) { item[0].disabled = item[1]; }); locks = [];
        if (editor()) editor().codemirror.setOption('readOnly', readOnly);
        form.removeAttribute('aria-busy'); busy = false;
    }
    function save(articleStatus, renderMarkdown) {
        if (!form || busy || saved || !editor()) return;
        var title = document.getElementById('articleTitle');
        if (!title.value.trim()) { notice('请先填写标题', 'error'); title.focus(); return; }
        var contentMd = editor().value();
        if (!contentMd.trim()) { notice('请先填写正文', 'error'); editor().codemirror.focus(); return; }
        if (window.AdminImagePaste && window.AdminImagePaste.pending() > 0) {
            notice('还有图片正在上传，传完后再保存', 'error'); return;
        }
        var html;
        try { html = renderMarkdown(contentMd); }
        catch (error) { notice('正文预览生成失败，内容已保留，请检查后重试', 'error'); return; }
        document.getElementById('articleContentMd').value = contentMd;
        document.getElementById('articleContent').value = html;
        document.getElementById('articleStatus').value = articleStatus;
        var payload = $(form).serialize();
        busy = true; lock(); notice('正在保存，请稍候…', 'saving');
        $.ajax({url: form.getAttribute('data-save-url'), type: 'post', data: payload, dataType: 'json', timeout: 45000})
            .done(function (data) {
                if (!data || data.flag !== true) {
                    unlock(); notice((data && data.msg ? data.msg + '。' : '保存未成功。') + '内容已保留，可继续修改。', 'error'); return;
                }
                saved = true; busy = false;
                try { editor().clearAutosavedValue(); } catch (ignored) { /* A storage failure must not hide a successful save. */ }
                form.removeAttribute('aria-busy'); notice(data.msg || '保存成功，正在返回列表…', 'success');
                window.setTimeout(function () { window.location.assign(form.getAttribute('data-return-url')); }, 700);
            }).fail(function (xhr) {
                unlock();
                notice(xhr.status === 401 || xhr.status === 403
                    ? '登录状态已变化，请另开页面登录；当前内容已保留。'
                    : '保存结果未确认，内容已保留。请先到列表检查，再决定是否重试。', 'error');
            });
    }
    document.addEventListener('DOMContentLoaded', function () {
        form = document.getElementById('articleFrom'); if (!form || !editor()) return;
        status = document.getElementById('editorSaveStatus');
        baseline = snapshot(document.getElementById('articleMd').defaultValue);
        editor().codemirror.on('change', update);
        form.addEventListener('input', update); form.addEventListener('change', update);
        // Explicit save buttons own the request; Enter must never fall back to a native GET.
        form.addEventListener('submit', function (event) { event.preventDefault(); });
        // Select2 changes do not dispatch a native change event.
        $(form).on('change', 'select', update);
        var slug = document.querySelector('[data-auto-slug]'), title = document.getElementById('articleTitle');
        if (slug && window.pinyinUtil) title.addEventListener('blur', function () {
            if (!slug.value.trim() && title.value.trim()) { slug.value = window.pinyinUtil.getPinyin(title.value.trim()).replace(/\s+/g, '-'); update(); }
        });
        window.addEventListener('beforeunload', function (event) {
            if (busy || dirty()) { event.preventDefault(); event.returnValue = ''; }
        });
        update();
    });
    window.AdminEditorForm = {save: save, hasUnsavedChanges: function () { return !!form && (busy || dirty()); }};
}(window, document, window.jQuery));
