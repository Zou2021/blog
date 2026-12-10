/**
 * 附件管理（七牛 img/）：筛选、复制链接、上传、带邮箱验证码的删除。
 *
 * <p>删除验证：第一次删除要先给博主邮箱发验证码；验证通过后本次登录内不再需要，
 * 服务端记在会话里（ImageDeleteVerifier），这里的 verified 只决定弹窗里要不要显示验证码输入框。</p>
 */
(function (window, document, $) {
    'use strict';

    var MAX_BYTES = 20 * 1024 * 1024;
    var IMAGE_TYPE = /^image\/(png|jpe?g|gif|webp|bmp)$/i;
    var grid = document.getElementById('imageGrid');
    if (!grid) {
        return;
    }
    var verified = grid.getAttribute('data-delete-verified') === 'true';
    var searchInput = document.getElementById('imageSearch');
    var filterSelect = document.getElementById('imageFilter');
    var emptyHint = document.getElementById('imageEmpty');
    var queue = document.getElementById('imageUploadQueue');

    function escapeHtml(text) {
        return String(text == null ? '' : text).replace(/[&<>"']/g, function (c) {
            return {'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[c];
        });
    }

    function notify(message, ok) {
        if (window.layer && typeof window.layer.msg === 'function') {
            window.layer.msg(message, {icon: ok ? 1 : 2, time: ok ? 1500 : 3500});
        } else {
            window.alert(message);
        }
    }

    function cards() {
        return Array.prototype.slice.call(grid.querySelectorAll('.image-card'));
    }

    // ---------- 筛选 ----------
    function applyFilter() {
        var address=new URL(window.location.href);
        address.searchParams.set('search',searchInput.value.trim());
        address.searchParams.set('state',filterSelect.value);
        address.searchParams.delete('page');
        window.location.assign(address.href);
    }
    searchInput.addEventListener('keydown', function(e){ if(e.key==='Enter'){e.preventDefault();applyFilter();} });
    searchInput.addEventListener('search',applyFilter);
    filterSelect.addEventListener('change',applyFilter);

    function refreshStats() { window.location.reload(); }

    // ---------- 复制 ----------
    function copyText(text) {
        return window.AdminClipboard.copy(text);
    }

    // ---------- 删除 ----------
    function referenceLines(card) {
        return Array.prototype.map.call(card.querySelectorAll('.image-card-reflist li'), function (li) {
            return li.textContent;
        });
    }

    function deleteDialogHtml(card) {
        var refs = referenceLines(card);
        var state = card.getAttribute('data-state');
        var html = '<div class="image-delete-dialog">'
            + '<p class="image-delete-name">' + escapeHtml(card.getAttribute('data-key')) + '</p>';
        if (refs.length) {
            html += '<div class="image-delete-refs' + (state === 'site' ? ' is-site' : '') + '">'
                + '<strong>' + (state === 'site' ? '站点页面写死在用这张图，删除后相关页面会直接裂图：' : '这张图还在被使用，删除后以下位置会裂图：') + '</strong><ul>';
            refs.forEach(function (line) {
                html += '<li>' + escapeHtml(line) + '</li>';
            });
            html += '</ul></div>';
        } else {
            html += '<p class="image-delete-safe">没有找到任何引用。</p>';
        }
        html += '<p class="image-delete-warn">七牛上的文件删除后无法恢复。</p>';
        if (!verified) {
            html += '<div class="image-delete-code">'
                + '<label for="imageDeleteCode">邮箱验证码</label>'
                + '<div class="image-delete-code-row">'
                + '<input id="imageDeleteCode" class="form-control" inputmode="numeric" autocomplete="one-time-code" maxlength="6" placeholder="6 位数字">'
                + '<button type="button" class="btn btn-outline-primary" id="imageSendCode">发送验证码</button>'
                + '</div><p class="image-delete-code-tip" id="imageCodeTip">验证一次后，本次登录内再删除不需要验证码。</p></div>';
        }
        return html + '</div>';
    }

    var countdownTimer = null;

    function startCountdown(button, seconds) {
        window.clearInterval(countdownTimer);
        var left = seconds;
        button.disabled = true;
        button.textContent = left + ' 秒后重发';
        countdownTimer = window.setInterval(function () {
            left--;
            if (left <= 0 || !button.isConnected) {
                window.clearInterval(countdownTimer);
                button.disabled = false;
                button.textContent = '重新发送';
                return;
            }
            button.textContent = left + ' 秒后重发';
        }, 1000);
    }

    function sendCode(button) {
        button.disabled = true;
        $.post('/admin/image/delete-code').done(function (result) {
            var tip = document.getElementById('imageCodeTip');
            if (result && result.flag) {
                if (tip) {
                    tip.textContent = result.msg;
                }
                startCountdown(button, (result.data && result.data.resendAfterSeconds) || 60);
                var input = document.getElementById('imageDeleteCode');
                if (input) {
                    input.focus();
                }
            } else {
                button.disabled = false;
                notify((result && result.msg) || '发送失败', false);
            }
        }).fail(function (xhr) {
            button.disabled = false;
            notify('发送失败（HTTP ' + xhr.status + '）', false);
        });
    }

    function removeCard(card) {
        card.parentNode.removeChild(card);
        refreshStats();
    }

    function confirmDelete(card) {
        var key = card.getAttribute('data-key');
        var busy = false;
        var index = window.layer.open({
            type: 1,
            title: '删除图片',
            skin: 'image-delete-layer',
            area: window.innerWidth < 576 ? ['92%', 'auto'] : ['480px', 'auto'],
            shadeClose: true,
            content: deleteDialogHtml(card),
            btn: ['确认删除', '取消'],
            success: function (layero) {
                var send = layero[0].querySelector('#imageSendCode');
                if (send) {
                    send.addEventListener('click', function () {
                        sendCode(send);
                    });
                }
            },
            yes: function (layerIndex, layero) {
                if (busy) {
                    return;
                }
                var params = {key: key};
                if (!verified) {
                    var input = layero[0].querySelector('#imageDeleteCode');
                    var code = input ? input.value.trim() : '';
                    if (!/^\d{6}$/.test(code)) {
                        notify('请输入邮箱里的 6 位验证码', false);
                        if (input) {
                            input.focus();
                        }
                        return;
                    }
                    params.code = code;
                }
                busy = true;
                params.references = card.getAttribute('data-references');
                $.post('/admin/image/delete', params).done(function (result) {
                    busy = false;
                    if (result && result.flag) {
                        verified = true;
                        window.clearInterval(countdownTimer);
                        window.layer.close(layerIndex);
                        removeCard(card);
                        notify('已删除', true);
                    } else {
                        notify((result && result.msg) || '删除失败', false);
                    }
                }).fail(function (xhr) {
                    busy = false;
                    notify('删除失败（HTTP ' + xhr.status + '）', false);
                });
            },
            end: function () {
                window.clearInterval(countdownTimer);
            }
        });
        return index;
    }

    grid.addEventListener('click', function (event) {
        var button = event.target.closest ? event.target.closest('button[data-action]') : null;
        if (!button) {
            return;
        }
        var card = button.closest('.image-card');
        var url = card.getAttribute('data-url');
        var action = button.getAttribute('data-action');
        if (action === 'copy-url' || action === 'copy-md') {
            copyText(action === 'copy-url' ? url : '![](' + url + ')').then(function () {
                notify(action === 'copy-url' ? '链接已复制' : 'Markdown 已复制', true);
            }, function () {
                window.prompt('复制失败，请手动复制：', action === 'copy-url' ? url : '![](' + url + ')');
            });
        } else if (action === 'delete') {
            confirmDelete(card);
        }
    });

    // ---------- 上传 ----------
    function queueItem(file) {
        var li = document.createElement('li');
        li.innerHTML = '<span class="image-upload-name"></span><span class="image-upload-status">等待上传</span>';
        li.querySelector('.image-upload-name').textContent = file.name || 'image';
        queue.appendChild(li);
        return li;
    }

    function setStatus(li, text, state) {
        li.className = state ? 'is-' + state : '';
        li.querySelector('.image-upload-status').textContent = text;
    }

    function uploadOne(file, li) {
        return new Promise(function (resolve) {
            if (!IMAGE_TYPE.test(file.type || '')) {
                setStatus(li, '不是支持的图片格式', 'error');
                resolve(false);
                return;
            }
            if (file.size > MAX_BYTES) {
                setStatus(li, '超过 20 MB', 'error');
                resolve(false);
                return;
            }
            setStatus(li, '上传中…', 'busy');
            var form = new FormData();
            form.append('file', file, file.name || 'image.png');
            $.ajax({url: '/admin/image/upload', type: 'POST', data: form, processData: false, contentType: false})
                .done(function (result) {
                    if (result && result.flag) {
                        setStatus(li, '完成', 'done');
                        resolve(true);
                    } else {
                        setStatus(li, (result && result.msg) || '上传失败', 'error');
                        resolve(false);
                    }
                })
                .fail(function (xhr) {
                    setStatus(li, '上传失败（HTTP ' + xhr.status + '）', 'error');
                    resolve(false);
                });
        });
    }

    function uploadFiles(fileList) {
        var files = Array.prototype.slice.call(fileList || []);
        if (!files.length) {
            return;
        }
        var items = files.map(queueItem);
        var succeeded = 0;
        // 逐张上传：服务器上行带宽小，并发反而更慢
        files.reduce(function (chain, file, i) {
            return chain.then(function () {
                return uploadOne(file, items[i]).then(function (ok) {
                    if (ok) {
                        succeeded++;
                    }
                });
            });
        }, Promise.resolve()).then(function () {
            if (succeeded > 0) {
                notify('上传完成 ' + succeeded + ' 张，正在刷新列表', true);
                window.setTimeout(function () {
                    window.location.reload();
                }, 900);
            }
        });
    }

    document.getElementById('imageUploadInput').addEventListener('change', function () {
        uploadFiles(this.files);
        this.value = '';
    });

    var overlay = document.getElementById('imageDropOverlay');
    var dragDepth = 0;

    function hasFiles(event) {
        var types = event.dataTransfer && event.dataTransfer.types;
        return types && Array.prototype.indexOf.call(types, 'Files') >= 0;
    }

    document.addEventListener('dragenter', function (event) {
        if (!hasFiles(event)) {
            return;
        }
        dragDepth++;
        overlay.classList.add('is-active');
    });
    document.addEventListener('dragleave', function (event) {
        if (!hasFiles(event)) {
            return;
        }
        dragDepth = Math.max(0, dragDepth - 1);
        if (!dragDepth) {
            overlay.classList.remove('is-active');
        }
    });
    document.addEventListener('dragover', function (event) {
        if (hasFiles(event)) {
            event.preventDefault();
        }
    });
    document.addEventListener('drop', function (event) {
        if (!hasFiles(event)) {
            return;
        }
        event.preventDefault();
        dragDepth = 0;
        overlay.classList.remove('is-active');
        uploadFiles(event.dataTransfer.files);
    });
}(window, document, window.jQuery));
