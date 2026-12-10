/**
 * 留言框「图片」按钮：访客选照片（或粘贴、拖入）→ 浏览器压缩 → 传七牛 → 缩略图条常驻输入框下方。
 *
 * <p>由 comment-sticker-picker.js 在挂表情包按钮时顺带挂上，所以文章页、留言板和两处回复弹窗都有。
 * 照片不插进文字中间，序列化时由 CommentStickerPicker.serializeEditor 追加在留言末尾
 * （{@link markupFor}），服务端按普通块级图片显示。</p>
 *
 * <p>几条约束：</p>
 * <ul>
 *   <li>一条留言的图片（含表情包）最多 4 张——AI 审核一次最多看 4 张，超出会转人工，显示会慢很多。</li>
 *   <li>非 GIF 一律在浏览器里重新编码成 JPEG、长边 1600px：体积降到几百 KB，
 *       也顺带去掉手机照片里的 EXIF（含拍摄地点）。GIF 保留动画、原样上传，服务端限 5 MB。</li>
 *   <li>还有照片没传完时，拦下「发布」按钮的点击，避免留言里少图。</li>
 * </ul>
 */
(function (window, document) {
    'use strict';

    var UPLOAD_URL = '/api/comments/images';
    var PART_BYTES = 256 * 1024;
    var MAX_IMAGES = 4;
    var MAX_EDGE = 1600;
    var JPEG_QUALITY = 0.85;
    var MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
    var MAX_SOURCE_BYTES = 40 * 1024 * 1024;
    var IMAGE_TYPE = /^image\//i;
    var SUBMIT_SELECTOR = '#comment-btn, .submit-btn';
    var sequence = 0;
    var states = [];

    function stickerCount(editor) {
        return editor.querySelectorAll('img[data-comment-image="sticker"]').length;
    }

    function remaining(state) {
        return Math.max(0, MAX_IMAGES - stickerCount(state.editor) - state.items.length);
    }

    function isBusyState(state) {
        return state.items.some(function (item) {
            return item.status === 'processing' || item.status === 'uploading';
        });
    }

    function stateOf(editor) {
        for (var i = 0; i < states.length; i++) {
            if (states[i].editor === editor) {
                return states[i];
            }
        }
        return null;
    }

    function escapeAttribute(value) {
        return String(value)
            .replace(/&/g, '&amp;')
            .replace(/"/g, '&quot;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;');
    }

    // ---------- 提示 ----------
    function say(state, message, isError) {
        window.clearTimeout(state.messageTimer);
        state.message.textContent = message;
        state.message.classList.toggle('is-error', !!isError);
        state.message.hidden = false;
        state.messageTimer = window.setTimeout(function () {
            state.message.hidden = true;
        }, isError ? 5000 : 3000);
    }

    // ---------- 压缩 ----------
    function loadImage(file) {
        return new Promise(function (resolve, reject) {
            var url = URL.createObjectURL(file);
            var image = new Image();
            image.onload = function () {
                resolve({image: image, url: url});
            };
            image.onerror = function () {
                URL.revokeObjectURL(url);
                reject(new Error('decode'));
            };
            image.src = url;
        });
    }

    function canvasToBlob(canvas) {
        return new Promise(function (resolve, reject) {
            canvas.toBlob(function (blob) {
                if (blob) {
                    resolve(blob);
                } else {
                    reject(new Error('encode'));
                }
            }, 'image/jpeg', JPEG_QUALITY);
        });
    }

    /** @return Promise<Blob>：GIF 原样；其余重新编码成 JPEG（白底，长边不超过 1600px） */
    function prepare(file) {
        if (/gif$/i.test(file.type)) {
            if (file.size > MAX_UPLOAD_BYTES) {
                return Promise.reject(new Error('GIF 动图超过 5 MB，换一张小一点的吧'));
            }
            return Promise.resolve(file);
        }
        if (file.size > MAX_SOURCE_BYTES) {
            return Promise.reject(new Error('图片太大了（超过 40 MB）'));
        }
        return loadImage(file).then(function (loaded) {
            var image = loaded.image;
            var width = image.naturalWidth;
            var height = image.naturalHeight;
            var scale = Math.min(1, MAX_EDGE / Math.max(width, height));
            var canvas = document.createElement('canvas');
            canvas.width = Math.max(1, Math.round(width * scale));
            canvas.height = Math.max(1, Math.round(height * scale));
            var context = canvas.getContext('2d');
            // 透明 PNG 转 JPEG 时底色会变黑，先铺白
            context.fillStyle = '#ffffff';
            context.fillRect(0, 0, canvas.width, canvas.height);
            context.drawImage(image, 0, 0, canvas.width, canvas.height);
            URL.revokeObjectURL(loaded.url);
            return canvasToBlob(canvas);
        }, function () {
            throw new Error('这张图片的格式浏览器处理不了，请换成 JPG 或 PNG');
        }).then(function (blob) {
            if (blob.size > MAX_UPLOAD_BYTES) {
                throw new Error('图片压缩后仍超过 5 MB，换一张吧');
            }
            return blob;
        });
    }

    // ---------- 上传 ----------
    function send(item, url, form, onProgress) {
        return new Promise(function (resolve, reject) {
            var xhr = new XMLHttpRequest();
            item.xhr = xhr;
            xhr.open('POST', url);
            xhr.timeout = 120000;
            xhr.upload.onprogress = function (event) {
                if (event.lengthComputable) onProgress(event.loaded / event.total);
            };
            function fail(message, status) {
                var error = new Error(message);
                error.status = status;
                reject(error);
            }
            xhr.onload = function () {
                var body;
                try { body = JSON.parse(xhr.responseText); } catch (ignored) { /* Non-JSON proxy response. */ }
                if (xhr.status === 200 && body && body.success) {
                    resolve(body);
                } else {
                    fail((body && body.message) || (xhr.status === 413 ? '图片太大，服务器没有接收' :
                        '上传失败（HTTP ' + xhr.status + '）'), xhr.status);
                }
            };
            xhr.onerror = function () { fail('上传连接中断，请点图片重试', 0); };
            xhr.ontimeout = function () { fail('上传超时，请点图片重试', 0); };
            xhr.onabort = function () { reject(new Error('aborted')); };
            xhr.send(form);
        });
    }

    function transferId() {
        if (window.crypto.randomUUID) return window.crypto.randomUUID();
        var bytes = window.crypto.getRandomValues(new Uint8Array(16));
        bytes[6] = (bytes[6] & 15) | 64;
        bytes[8] = (bytes[8] & 63) | 128;
        return Array.from(bytes, function (n, i) {
            return ([4, 6, 8, 10].indexOf(i) >= 0 ? '-' : '') + ('0' + n.toString(16)).slice(-2);
        }).join('');
    }

    async function upload(item, blob, onProgress) {
        var filename = /gif$/i.test(blob.type) ? 'photo.gif' : 'photo.jpg';
        if (blob.size <= PART_BYTES) {
            var single = new FormData();
            single.append('file', blob, filename);
            var response = await send(item, UPLOAD_URL, single, function (fraction) {
                onProgress(Math.min(99, Math.round(fraction * 100)));
            });
            if (!response.url) throw new Error('未收到图片地址，请重试');
            return response.url;
        }
        if (!item.transfer) item.transfer = {id: transferId(), offset: 0};
        var state = item.transfer;
        var retries = 0, restarted = false;
        while (state.offset < blob.size && !item.removed) {
            var end = Math.min(state.offset + PART_BYTES, blob.size);
            var part = new FormData();
            part.append('id', state.id);
            part.append('size', String(blob.size));
            part.append('offset', String(state.offset));
            part.append('file', blob.slice(state.offset, end), filename);
            try {
                var body = await send(item, UPLOAD_URL + '/parts', part, function (fraction) {
                    var sent = state.offset + fraction * (end - state.offset);
                    onProgress(Math.min(99, Math.floor(100 * sent / blob.size)));
                });
                if (body.url) return body.url;
                if (end === blob.size) throw new Error('未收到图片地址，请重试');
                state.offset = end;
                retries = 0;
            } catch (error) {
                if (error.status === 410 && !restarted) {
                    state.id = transferId();
                    state.offset = 0;
                    restarted = true;
                    retries = 0;
                    continue;
                }
                if (error.status !== 0 || item.removed || retries >= 2) throw error;
                retries++;
                await new Promise(function (resolve) { window.setTimeout(resolve, 450 * retries); });
            }
        }
        throw new Error('aborted');
    }

    function start(state, item) {
        item.status = 'processing';
        item.progress = 0;
        item.error = '';
        render(state);
        (item.prepared ? Promise.resolve(item.prepared) : prepare(item.file)).then(function (blob) {
            if (item.removed) {
                return null;
            }
            item.prepared = blob;
            item.status = 'uploading';
            render(state);
            return upload(item, blob, function (percent) {
                item.progress = percent;
                updateProgress(item);
            });
        }).then(function (url) {
            if (item.removed || !url) {
                return;
            }
            item.prepared = null;
            item.transfer = null;
            item.status = 'done';
            item.url = url;
            item.xhr = null;
            render(state);
            state.onChange();
        }).catch(function (error) {
            if (item.removed) {
                return;
            }
            item.status = 'error';
            item.xhr = null;
            item.error = error && error.message ? error.message : '上传失败';
            render(state);
            say(state, item.error, true);
        });
    }

    // ---------- 选择 ----------
    function addFiles(state, fileList) {
        var files = Array.prototype.filter.call(fileList || [], function (file) {
            return file && IMAGE_TYPE.test(file.type || '');
        });
        if (!files.length) {
            return;
        }
        var room = remaining(state);
        if (room <= 0) {
            say(state, '一条留言最多 4 张图片（含表情包）', true);
            return;
        }
        if (files.length > room) {
            say(state, '一条留言最多 4 张图片（含表情包），只添加了前 ' + room + ' 张', true);
            files = files.slice(0, room);
        }
        files.forEach(function (file) {
            sequence += 1;
            var item = {
                id: 'p' + sequence,
                file: file,
                preview: URL.createObjectURL(file),
                status: 'processing',
                progress: 0,
                url: '',
                error: '',
                xhr: null,
                removed: false
            };
            state.items.push(item);
            start(state, item);
        });
    }

    function cancelUpload(item) {
        item.removed = true;
        if (item.xhr) item.xhr.abort();
        if (item.transfer) {
            var form = new FormData();
            form.append('id', item.transfer.id);
            window.fetch(UPLOAD_URL + '/parts/cancel', {method: 'POST', body: form})
                .catch(function () { /* Abandoned transfers also expire server-side. */ });
        }
    }

    function removeItem(state, id) {
        state.items = state.items.filter(function (item) {
            if (item.id !== id) {
                return true;
            }
            cancelUpload(item);
            URL.revokeObjectURL(item.preview);
            return false;
        });
        render(state);
        state.onChange();
    }

    // ---------- 渲染 ----------
    function statusLabel(item) {
        if (item.status === 'processing') {
            return '处理中';
        }
        if (item.status === 'uploading') {
            return item.progress + '%';
        }
        if (item.status === 'error') {
            return '重试';
        }
        return '';
    }

    function updateProgress(item) {
        var badge = item.element && item.element.querySelector('.comment-photo-status');
        if (badge) {
            badge.textContent = statusLabel(item);
        }
    }

    function render(state) {
        var strip = state.strip;
        strip.innerHTML = '';
        state.items.forEach(function (item) {
            var tile = document.createElement('div');
            tile.className = 'comment-photo-item is-' + item.status;
            tile.setAttribute('data-photo-id', item.id);
            var image = document.createElement('img');
            image.src = item.preview;
            image.alt = '';
            // 缩略图本身是「查看大图」的点按目标（大图由各页的图片预览脚本在 body 上统一接管）。
            // 不标成可点，手机浏览器会把点在图上的手指吸到右上角的删除按钮上，想看图却把图删了
            image.tabIndex = 0;
            image.setAttribute('role', 'button');
            image.setAttribute('aria-label', '查看大图');
            tile.appendChild(image);
            if (item.status !== 'done') {
                var badge = document.createElement('button');
                badge.type = 'button';
                badge.className = 'comment-photo-status';
                badge.textContent = statusLabel(item);
                if (item.status === 'error') {
                    badge.setAttribute('aria-label', '重新上传：' + item.error);
                    badge.title = item.error;
                } else {
                    badge.tabIndex = -1;
                    badge.setAttribute('aria-hidden', 'true');
                }
                tile.appendChild(badge);
            }
            var remove = document.createElement('button');
            remove.type = 'button';
            remove.className = 'comment-photo-remove';
            remove.setAttribute('aria-label', '移除这张图片');
            remove.innerHTML = '<i class="fas fa-times" aria-hidden="true"></i>';
            tile.appendChild(remove);
            item.element = tile;
            strip.appendChild(tile);
        });
        var room = remaining(state);
        if (state.items.length && room > 0) {
            var add = document.createElement('button');
            add.type = 'button';
            add.className = 'comment-photo-add';
            add.setAttribute('aria-label', '继续添加图片');
            add.innerHTML = '<i class="fas fa-plus" aria-hidden="true"></i><span>'
                + (MAX_IMAGES - room) + '/' + MAX_IMAGES + '</span>';
            strip.appendChild(add);
        }
        strip.hidden = state.items.length === 0;
        state.trigger.classList.toggle('has-photos', state.items.length > 0);
    }

    // ---------- 剪贴板 ----------
    /** 与后台编辑器同一套判断：Word/Excel 复制文字时附带的截图不当图片处理 */
    function imagesFromClipboard(data) {
        if (!data) {
            return [];
        }
        var files = [];
        Array.prototype.forEach.call(data.items || [], function (item) {
            if (item.kind === 'file' && IMAGE_TYPE.test(item.type || '')) {
                var file = item.getAsFile();
                if (file) {
                    files.push(file);
                }
            }
        });
        if (!files.length) {
            return files;
        }
        var text = ((data.getData && data.getData('text/plain')) || '').trim();
        if (!text || /^https?:\/\/\S+$/i.test(text)) {
            return files;
        }
        var names = {};
        files.forEach(function (file) {
            names[file.name] = true;
        });
        var allNames = text.split(/\r\n|\r|\n/).every(function (line) {
            return names[line.trim()];
        });
        return allNames ? files : [];
    }

    // ---------- 挂载 ----------
    function attach(options) {
        options = options || {};
        var editor = options.editor;
        var after = options.after;
        if (!editor || !after || !after.parentNode || stateOf(editor)) {
            return null;
        }
        var state = {
            editor: editor,
            items: [],
            onChange: typeof options.onChange === 'function' ? options.onChange : function () {},
            messageTimer: null,
            cleanups: []
        };

        var trigger = document.createElement('button');
        trigger.type = 'button';
        trigger.className = 'comment-photo-trigger';
        trigger.setAttribute('aria-label', '上传图片');
        trigger.title = '上传图片（最多 4 张，也可以粘贴或拖进来）';
        trigger.innerHTML = '<i class="far fa-image" aria-hidden="true"></i>';

        var input = document.createElement('input');
        input.type = 'file';
        input.accept = 'image/*';
        input.multiple = true;
        input.hidden = true;
        input.className = 'comment-photo-input';

        var strip = document.createElement('div');
        strip.className = 'comment-photo-strip';
        strip.hidden = true;
        strip.setAttribute('aria-label', '已选图片');

        var message = document.createElement('p');
        message.className = 'comment-photo-message';
        message.setAttribute('role', 'status');
        message.setAttribute('aria-live', 'polite');
        message.hidden = true;

        after.parentNode.insertBefore(trigger, after.nextSibling);
        trigger.parentNode.insertBefore(input, trigger.nextSibling);
        editor.parentNode.insertBefore(strip, editor.nextSibling);
        strip.parentNode.insertBefore(message, strip.nextSibling);

        state.trigger = trigger;
        state.input = input;
        state.strip = strip;
        state.message = message;

        function listen(target, type, handler, capture) {
            target.addEventListener(type, handler, capture || false);
            state.cleanups.push(function () {
                target.removeEventListener(type, handler, capture || false);
            });
        }

        listen(trigger, 'click', function (event) {
            event.preventDefault();
            if (remaining(state) <= 0) {
                say(state, '一条留言最多 4 张图片（含表情包）', true);
                return;
            }
            input.value = '';
            input.click();
        });
        listen(input, 'change', function () {
            addFiles(state, input.files);
            input.value = '';
        });
        listen(strip, 'click', function (event) {
            var target = event.target.closest ? event.target.closest('button') : null;
            if (!target) {
                return;
            }
            event.preventDefault();
            if (target.classList.contains('comment-photo-add')) {
                trigger.click();
                return;
            }
            var tile = target.closest('.comment-photo-item');
            var id = tile && tile.getAttribute('data-photo-id');
            if (!id) {
                return;
            }
            if (target.classList.contains('comment-photo-remove')) {
                removeItem(state, id);
                return;
            }
            if (target.classList.contains('comment-photo-status')) {
                state.items.forEach(function (item) {
                    if (item.id === id && item.status === 'error') {
                        start(state, item);
                    }
                });
            }
        });
        listen(strip, 'keydown', function (event) {
            var image = event.target;
            if ((event.key === 'Enter' || event.key === ' ') && image.tagName === 'IMG' && image.closest('.comment-photo-item')) {
                event.preventDefault();
                image.click();
            }
        });
        listen(editor, 'paste', function (event) {
            var files = imagesFromClipboard(event.clipboardData);
            if (!files.length) {
                return;
            }
            event.preventDefault();
            event.stopPropagation();
            addFiles(state, files);
        }, true);
        listen(editor, 'dragover', function (event) {
            if (event.dataTransfer && Array.prototype.indexOf.call(event.dataTransfer.types || [], 'Files') >= 0) {
                event.preventDefault();
            }
        });
        listen(editor, 'drop', function (event) {
            var files = event.dataTransfer && event.dataTransfer.files;
            if (!files || !files.length) {
                return;
            }
            event.preventDefault();
            addFiles(state, files);
        });

        // 照片没传完时拦下「发布」：捕获阶段先于各页面自己的提交处理
        var scope = editor.closest('.reply-modal') || editor.closest('form') || document;
        listen(scope, 'click', function (event) {
            var button = event.target.closest ? event.target.closest(SUBMIT_SELECTOR) : null;
            if (!button || !isBusyState(state)) {
                return;
            }
            event.preventDefault();
            event.stopImmediatePropagation();
            say(state, '还有图片在上传，传完再发布', true);
        }, true);

        states.push(state);
        return state;
    }

    function clear(editor) {
        var state = editor && stateOf(editor);
        if (!state) {
            return;
        }
        state.items.forEach(function (item) {
            cancelUpload(item);
            URL.revokeObjectURL(item.preview);
        });
        state.items = [];
        window.clearTimeout(state.messageTimer);
        state.message.hidden = true;
        render(state);
    }

    function destroy(state) {
        if (!state || states.indexOf(state) < 0) {
            return;
        }
        clear(state.editor);
        window.clearTimeout(state.messageTimer);
        state.cleanups.forEach(function (cleanup) {
            cleanup();
        });
        [state.trigger, state.input, state.strip, state.message].forEach(function (element) {
            if (element && element.parentNode) {
                element.parentNode.removeChild(element);
            }
        });
        states = states.filter(function (other) {
            return other !== state;
        });
    }

    /** 已传好的照片，序列化成留言末尾的图片标记 */
    function markupFor(editor) {
        var state = editor && stateOf(editor);
        if (!state) {
            return '';
        }
        return state.items.filter(function (item) {
            return item.status === 'done' && item.url;
        }).map(function (item) {
            return '<img src="' + escapeAttribute(item.url) + '" alt="评论图片">';
        }).join('\n');
    }

    function isBusy(editor) {
        var state = editor && stateOf(editor);
        return !!state && isBusyState(state);
    }

    window.CommentPhotoUpload = {
        attach: attach,
        destroy: destroy,
        clear: clear,
        markupFor: markupFor,
        isBusy: isBusy,
        // 供测试
        _imagesFromClipboard: imagesFromClipboard
    };
}(window, document));
