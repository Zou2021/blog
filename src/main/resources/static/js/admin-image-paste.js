/**
 * 文章编辑器：Ctrl+V 粘贴 / 拖入图片，自动传七牛 img/ 目录，正文里只留 ![](外链)。
 *
 * <p>替换掉原来的 inline-attachment 插件（它传到服务器本地 /upload/，还有几个毛病）：
 * 占位符写死成同一个，连贴两张会串位；成功后用 setValue 整篇重写，撤销历史清空、光标乱跳；
 * 失败时占位符永远留在正文里，也没有任何提示。</p>
 */
(function (window, document) {
    'use strict';

    // 与服务端 qiniu.image.max-bytes / multipart 上限一致
    var MAX_BYTES = 20 * 1024 * 1024;
    var IMAGE_TYPE = /^image\/(png|jpe?g|gif|webp|bmp)$/i;
    var sequence = 0;
    var pending = 0;

    function notify(message, isError) {
        if (window.layer && typeof window.layer.msg === 'function') {
            window.layer.msg(message, {icon: isError ? 2 : 1, time: isError ? 4000 : 1500});
        } else if (isError) {
            window.alert(message);
        }
    }

    function imageFiles(list) {
        var files = [];
        for (var i = 0; list && i < list.length; i++) {
            if (list[i] && IMAGE_TYPE.test(list[i].type || '')) {
                files.push(list[i]);
            }
        }
        return files;
    }

    /**
     * 剪贴板里哪些文件应当当作「粘贴图片」上传。
     *
     * <p>Word / Excel / WPS 复制一段文字时，剪贴板里除了文字还会附带一张这段内容的渲染截图；
     * 这时用户要的是文字，不能把截图传上去。只有下面几种情况才按图片处理：
     * 没有文字（截图、浏览器「复制图片」）、文字就是文件名（从访达 / 资源管理器复制图片文件）、
     * 文字只是一个链接（部分浏览器「复制图片」会顺带放图片地址）。</p>
     */
    function imagesFromClipboard(data) {
        if (!data) {
            return [];
        }
        var files = [];
        var items = data.items || [];
        for (var i = 0; i < items.length; i++) {
            if (items[i].kind === 'file' && IMAGE_TYPE.test(items[i].type || '')) {
                var file = items[i].getAsFile();
                if (file) {
                    files.push(file);
                }
            }
        }
        if (!files.length) {
            files = imageFiles(data.files);
        }
        if (!files.length) {
            return files;
        }
        var text = (data.getData ? data.getData('text/plain') : '') || '';
        text = text.trim();
        if (!text || /^https?:\/\/\S+$/i.test(text)) {
            return files;
        }
        var names = {};
        files.forEach(function (f) {
            names[f.name] = true;
        });
        var lines = text.split(/\r\n|\r|\n/);
        for (var j = 0; j < lines.length; j++) {
            if (!names[lines[j].trim()]) {
                return [];
            }
        }
        return files;
    }

    function uploadError(xhr) {
        if (xhr.status === 401 && xhr.getResponseHeader('X-Admin-Login-Required') === '1') {
            if (window.AdminSession) window.AdminSession.requireLogin();
            return '登录已失效，图片未上传；请重新登录后再试';
        }
        if (xhr.status === 0) {
            return '网络中断，图片没有传上去';
        }
        if (xhr.status === 413) {
            return '图片太大，超过了服务器上限';
        }
        if (xhr.status !== 200) {
            return '上传失败（HTTP ' + xhr.status + '）';
        }
        var result;
        try {
            result = JSON.parse(xhr.responseText);
        } catch (e) {
            return '上传失败：服务器没有返回结果，可能登录已过期，请刷新页面后重试';
        }
        if (!result || !result.flag || !result.data) {
            return (result && result.msg) || '上传失败';
        }
        return null;
    }

    function upload(file, done) {
        var form = new FormData();
        form.append('file', file, file.name || 'image.png');
        var xhr = new XMLHttpRequest();
        xhr.open('POST', '/admin/article/image');
        xhr.setRequestHeader('X-Requested-With', 'XMLHttpRequest');
        if (window.blogCsrfHeader && window.blogCsrfToken) {
            xhr.setRequestHeader(window.blogCsrfHeader, window.blogCsrfToken);
        }
        xhr.onload = xhr.onerror = xhr.ontimeout = function () {
            var error = uploadError(xhr);
            done(error, error ? null : JSON.parse(xhr.responseText).data);
        };
        xhr.timeout = 120000;
        xhr.send(form);
    }

    /** 把占位符换成最终文本；用户在上传期间删掉了占位符就什么也不做。 */
    function replacePlaceholder(cm, placeholder, text) {
        var index = cm.getValue().indexOf(placeholder);
        if (index < 0) {
            return false;
        }
        // replaceRange 只改这一段：撤销历史、光标和滚动位置都保留
        cm.replaceRange(text, cm.posFromIndex(index), cm.posFromIndex(index + placeholder.length), '+image');
        return true;
    }

    function insertImages(cm, files) {
        var accepted = files.filter(function (file) {
            if (file.size > MAX_BYTES) {
                notify('图片超过 20 MB，请压缩后再传', true);
                return false;
            }
            return true;
        });
        if (!accepted.length) {
            return;
        }
        var placeholders = accepted.map(function () {
            sequence += 1;
            return '![图片上传中…#' + sequence + '-' + Date.now().toString(36) + ']()';
        });
        cm.replaceSelection(placeholders.join('\n\n'));
        cm.focus();
        accepted.forEach(function (file, i) {
            pending += 1;
            upload(file, function (error, url) {
                pending -= 1;
                if (error) {
                    replacePlaceholder(cm, placeholders[i], '');
                    notify(error, true);
                    return;
                }
                if (!replacePlaceholder(cm, placeholders[i], '![](' + url + ')')) {
                    notify('图片已上传，但正文里的占位符被删掉了，没有插入', true);
                }
            });
        });
    }

    function attach(cm) {
        if (!cm || typeof cm.on !== 'function') {
            return;
        }
        cm.on('paste', function (editor, event) {
            var files = imagesFromClipboard(event.clipboardData);
            if (!files.length) {
                return;
            }
            event.preventDefault();
            insertImages(editor, files);
        });
        cm.on('drop', function (editor, event) {
            var files = imageFiles(event.dataTransfer && event.dataTransfer.files);
            if (!files.length) {
                return;
            }
            event.preventDefault();
            editor.setCursor(editor.coordsChar({left: event.clientX, top: event.clientY}, 'window'));
            insertImages(editor, files);
        });
    }

    window.AdminImagePaste = {
        attach: attach,
        /** 还有几张图没传完。发布前要等它归零，否则正文里会留下占位符。 */
        pending: function () {
            return pending;
        },
        // 供测试
        _imagesFromClipboard: imagesFromClipboard
    };
}(window, document));
