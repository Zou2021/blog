/* Navigation and safe confirmation shared by the admin workspace. */
(function () {
    'use strict';
    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('[data-avatar-fallback]').forEach(function (image) {
            function fallbackAvatar() {
                if (image.dataset.avatarFallbackUsed) return;
                image.dataset.avatarFallbackUsed = 'true';
                image.src = image.getAttribute('data-avatar-fallback');
            }
            image.addEventListener('error', fallbackAvatar);
            if (image.complete && !image.naturalWidth) fallbackAvatar();
        });
        var shortcut = /Mac|iPhone|iPad|iPod/.test(navigator.platform || '') ? '⌘ K' : 'Ctrl K';
        document.querySelectorAll('[data-admin-command-shortcut]').forEach(function (label) { label.textContent = shortcut; });
        var heading = document.querySelector('.app-title h1');
        var context = document.querySelector('[data-admin-context]');
        if (heading && context) context.textContent = heading.textContent.trim();
        var links = Array.from(document.querySelectorAll('.app-menu a[href]')).filter(function (a) {
            return a.getAttribute('href').indexOf('/admin') === 0;
        });
        var editorLabels = {'Bold':'加粗','Italic':'斜体','Heading':'标题','Code':'代码','Quote':'引用','Generic List':'无序列表','Numbered List':'有序列表','Clean block':'清除格式','Create Link':'插入链接','Insert Image':'插入图片','Insert Table':'插入表格','Insert Horizontal Line':'分隔线','Toggle Preview':'切换预览','Toggle Side by Side':'分栏预览','Toggle Fullscreen':'全屏编辑'};
        document.querySelectorAll('.CodeMirror textarea').forEach(function (field) { field.setAttribute('aria-label', '正文（Markdown）'); });
        document.querySelectorAll('.editor-toolbar a:not([href])').forEach(function (button) {
            var title = button.getAttribute('title') || '';
            var name = title.split(' (')[0];
            button.setAttribute('role', 'button'); button.setAttribute('tabindex', '0');
            button.setAttribute('aria-label', editorLabels[name] || name);
            button.addEventListener('keydown', function (e) {
                if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); button.click(); }
            });
        });
        if (!links.length) return;

        function dialog(html, className) {
            var el = document.createElement('dialog');
            el.className = 'admin-dialog ' + className;
            el.innerHTML = html;
            document.body.appendChild(el);
            var trigger, lock;
            el.openPanel = function () {
                if (window.AdminShell) window.AdminShell.closeSidebar();
                trigger = document.activeElement;
                if (window.PageScrollStability) lock = window.PageScrollStability.acquire(className);
                el.showModal();
            };
            el.addEventListener('keydown', function (e) {
                if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); el.close(); }
            });
            el.addEventListener('close', function () {
                if (lock && window.PageScrollStability) window.PageScrollStability.release(lock);
                lock = null;
                if (trigger && trigger.isConnected && !trigger.closest('[inert]')) trigger.focus({preventScroll: true});
            });
            el.addEventListener('click', function (e) {
                if (e.target !== el) return;
                var box = el.getBoundingClientRect();
                if (e.clientX < box.left || e.clientX > box.right || e.clientY < box.top || e.clientY > box.bottom) el.close();
            });
            el.querySelectorAll('[data-panel-close]').forEach(function (b) { b.addEventListener('click', function () { el.close(); }); });
            return el;
        }
        var palette = dialog('<div class="admin-command-head"><i class="fa fa-search" aria-hidden="true"></i><label class="sr-only" for="admin-command-input">查找后台页面</label><input id="admin-command-input" type="search" autocomplete="off" placeholder="想去哪个页面？" aria-controls="admin-command-results"><button type="button" data-panel-close aria-label="关闭查找">Esc</button></div><div class="admin-command-results" id="admin-command-results" aria-live="polite"></div><div class="admin-command-foot">↑ ↓ 选择 · Enter 打开 <span>查找页面</span></div>', 'admin-command');
        palette.setAttribute('aria-label', '查找后台页面');
        var input = palette.querySelector('input'), results = palette.querySelector('.admin-command-results'), selected = 0;
        function paintSelection() {
            Array.from(results.querySelectorAll('a')).forEach(function (a, i) { a.classList.toggle('is-selected', i === selected); });
        }
        function renderCommands() {
            var query = input.value.trim().toLowerCase();
            results.replaceChildren(); selected = 0;
            links.filter(function (a) { return !query || (a.textContent + ' ' + a.getAttribute('href')).toLowerCase().indexOf(query) >= 0; }).forEach(function (source) {
                var a = document.createElement('a'); a.href = source.getAttribute('href');
                var icon = source.querySelector('.fa');
                if (icon) { var copy = icon.cloneNode(); copy.setAttribute('aria-hidden', 'true'); a.appendChild(copy); }
                var title = document.createElement('span'); title.textContent = source.textContent.trim(); a.appendChild(title);
                var hint = document.createElement('small'); hint.textContent = source.closest('.treeview-menu') ? '炊想小程序' : '博客工作台'; a.appendChild(hint);
                results.appendChild(a);
            });
            if (!results.children.length) {
                var empty = document.createElement('p'); empty.className = 'admin-command-empty'; empty.textContent = '🔎 没有找到页面，试试“文章”或“菜谱”'; results.appendChild(empty);
            }
            paintSelection();
        }
        function openCommands() { if (palette.open) return; renderCommands(); palette.openPanel(); input.focus(); }
        document.querySelectorAll('[data-admin-command]').forEach(function (b) { b.addEventListener('click', openCommands); });
        input.addEventListener('input', renderCommands);
        input.addEventListener('keydown', function (e) {
            var choices = results.querySelectorAll('a'); if (!choices.length) return;
            if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
                e.preventDefault(); selected = (selected + (e.key === 'ArrowDown' ? 1 : -1) + choices.length) % choices.length;
                paintSelection(); choices[selected].scrollIntoView({block: 'nearest'});
            } else if (e.key === 'Enter') { e.preventDefault(); choices[selected].click(); }
        });
        document.addEventListener('keydown', function (e) {
            if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
                // The writing editor owns this shortcut for inserting links.
                if (e.defaultPrevented || (e.target.closest && e.target.closest('.CodeMirror'))) return;
                e.preventDefault(); if (palette.open) palette.close(); else openCommands();
            }
        });
        palette.addEventListener('close', function () { input.value = ''; });

        var confirmation = dialog('<div class="admin-confirm-icon" aria-hidden="true"><i class="fa fa-exclamation-circle"></i></div><h2 id="admin-confirm-title">请确认这次操作</h2><p id="admin-confirm-description"></p><div class="admin-confirm-actions"><button type="button" class="btn btn-outline-secondary" data-panel-close>取消</button><button type="button" class="btn btn-danger" data-panel-confirm>确认操作</button></div>', 'admin-confirm');
        confirmation.setAttribute('aria-labelledby', 'admin-confirm-title');
        confirmation.setAttribute('aria-describedby', 'admin-confirm-description');
        var pending = null, allowed = new WeakSet();
        function ask(message, action) {
            if (confirmation.open) return;
            pending = action; confirmation.querySelector('p').textContent = message;
            confirmation.openPanel(); confirmation.querySelector('[data-panel-close]').focus();
        }
        confirmation.querySelector('[data-panel-confirm]').addEventListener('click', function () {
            var action = pending; pending = null; confirmation.close(); if (action) action();
        });
        confirmation.addEventListener('close', function () { pending = null; });
        document.addEventListener('submit', function (e) {
            var form = e.target, message = form.getAttribute('data-confirm');
            if (!message) return;
            if (allowed.has(form)) { allowed.delete(form); return; }
            e.preventDefault(); var submitter = e.submitter;
            ask(message, function () { allowed.add(form); if (submitter) form.requestSubmit(submitter); else form.requestSubmit(); });
        }, true);
        document.addEventListener('click', function (e) {
            var button = e.target.closest('[data-admin-confirm]'); if (!button) return;
            if (allowed.has(button)) { allowed.delete(button); return; }
            e.preventDefault(); e.stopImmediatePropagation();
            ask(button.getAttribute('data-admin-confirm'), function () { allowed.add(button); button.click(); });
        }, true);
    });
}());
