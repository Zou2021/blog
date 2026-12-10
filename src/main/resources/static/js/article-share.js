/* 文章分享：分享海报（canvas 生成、长按保存）、复制链接、操作结果弹窗。
   （2026-10-09 前叫 extracted/pinghsu-post-4.js，从云笺模板的内联脚本抽出来的） */
// 显示自定义弹窗
    function showAlert(title, message) {
        const alertDiv = document.getElementById('custom-alert');
        const alertTitle = document.getElementById('alert-title');
        const alertMessage = document.getElementById('alert-message');

        alertTitle.textContent = title;
        alertMessage.textContent = message;
        alertDiv.style.display = 'flex';

        // 添加微小动画
        setTimeout(() => {
            alertDiv.querySelector('div').style.transform = 'scale(1)';
            alertDiv.querySelector('div').style.opacity = '1';
        }, 10);
    }

    // ==================== 分享功能 ====================
    // 海报 375 × 600（导出 2 倍）：上面封面和分类，中间日期 / 标题 / 摘要 / 标签，撕线下面的票根放作者和二维码。
    // 封面、头像从七牛取：它带 Access-Control-Allow-Origin: *，画进 canvas 之后还能导出；取不到或 6 秒没回来就用渐变底、字头像
    // （2026-10-03 用户：海报 UI 和排版重构、美化）
    var POSTER_FONT = '"PingFang SC", "HarmonyOS Sans SC", "MiSans", "Hiragino Sans GB", "Microsoft YaHei", "Noto Sans SC", sans-serif';
    var POSTER_AVATAR = '/images/avatar-default.svg';
    var posterGeneration = 0;

    // 生成分享图片
    function generateShareImage() {
        var canvas = document.getElementById('shareImageCanvas');
        var ctx = canvas.getContext('2d');
        var data = collectPosterData();
        var generation = ++posterGeneration;

        var width = 375;
        var height = 600;
        var pixelRatio = 2;
        canvas.width = width * pixelRatio;
        canvas.height = height * pixelRatio;
        canvas.style.width = width + 'px';
        canvas.style.height = height + 'px';

        return Promise.all([
            loadPosterImage(posterCoverUrl(data.cover)),
            loadPosterImage(POSTER_AVATAR)
        ]).then(function (images) {
            // 图片还在路上时弹窗被关掉又打开了：旧的这次不再往画布上画
            if (generation !== posterGeneration) return null;
            ctx.setTransform(pixelRatio, 0, 0, pixelRatio, 0, 0);
            ctx.clearRect(0, 0, width, height);
            var qr = drawPoster(ctx, width, height, data, images[0], images[1]);

            return new Promise(function (resolve) {
                var qrContainer = document.createElement('div');
                qrContainer.style.cssText = 'position:fixed;left:-9999px;top:-9999px;';
                document.body.appendChild(qrContainer);

                function finishQrRender() {
                    if (qrContainer.parentNode) {
                        qrContainer.parentNode.removeChild(qrContainer);
                    }
                    resolve(generation === posterGeneration ? canvas : null);
                }

                function drawQr(source) {
                    if (generation !== posterGeneration) return;
                    ctx.save();
                    ctx.imageSmoothingEnabled = false;
                    ctx.drawImage(source, qr.x, qr.y, qr.size, qr.size);
                    ctx.restore();
                }

                try {
                    // 按导出像素画二维码，缩小贴进去模块边缘才清楚（以前按 84 画再放大两倍，是糊的）
                    new QRCode(qrContainer, {
                        text: data.url,
                        width: qr.size * pixelRatio,
                        height: qr.size * pixelRatio,
                        colorDark: '#151e2f',
                        colorLight: '#ffffff',
                        correctLevel: QRCode.CorrectLevel.M
                    });

                    setTimeout(function () {
                        var qrCanvas = qrContainer.querySelector('canvas');
                        var qrImg = qrContainer.querySelector('img');
                        if (qrCanvas) {
                            drawQr(qrCanvas);
                            finishQrRender();
                            return;
                        }

                        if (qrImg && qrImg.src) {
                            var tempImg = new Image();
                            tempImg.onload = function () {
                                drawQr(tempImg);
                                finishQrRender();
                            };
                            tempImg.onerror = finishQrRender;
                            tempImg.src = qrImg.src;
                            return;
                        }

                        finishQrRender();
                    }, 30);
                } catch (e) {
                    console.error('二维码生成失败:', e);
                    finishQrRender();
                }
            });
        });
    }

    // 海报上的文字都从页面取：标题、摘要、日期、链接在每套主题的文章页里都有；
    // 封面、分类、标签、字数、阅读时长由分享弹窗上的 data-* 带过来
    function collectPosterData() {
        var modal = document.getElementById('shareImageModal');
        var info = (modal && modal.dataset) || {};

        // 云笺/纸墨/画报/格致的标题里套了 <a>，星河/流萤的标题是纯文字
        var articleTitle = document.querySelector('.post-title a') || document.querySelector('.post-title');
        var title = articleTitle ? articleTitle.textContent.replace(/\s+/g, ' ').trim() : '';
        if (!title) title = (document.title || '').split(' - ')[0].trim();

        var summaryMeta = document.querySelector('meta[name="description"]');
        var summary = summaryMeta ? (summaryMeta.getAttribute('content') || '').replace(/\s+/g, ' ').trim() : '';
        var articleContent = document.getElementById('article-content');
        if (!summary && articleContent) {
            summary = Array.prototype.map.call(articleContent.querySelectorAll('p'), function (paragraph) {
                return (paragraph.innerText || paragraph.textContent || '').replace(/\s+/g, ' ').trim();
            }).filter(function (paragraph) {
                return paragraph.length > 0;
            }).join(' ').trim().substring(0, 600);
        }

        var timeElement = document.querySelector('time[itemprop="datePublished"]');
        var dateMatch = timeElement ? timeElement.textContent.match(/(\d{4})-(\d{1,2})-(\d{1,2})/) : null;
        var now = new Date();
        var date = dateMatch
            ? dateMatch[1] + '.' + ('0' + dateMatch[2]).slice(-2) + '.' + ('0' + dateMatch[3]).slice(-2)
            : now.getFullYear() + '.' + ('0' + (now.getMonth() + 1)).slice(-2) + '.' + ('0' + now.getDate()).slice(-2);

        var articleHref = document.getElementById('articleHref');
        var words = parseInt(info.words, 10) || 0;
        var readTime = parseInt(info.readTime, 10) || 0;

        // 摘要里的 Markdown 行内代码记号（`emqx start`）在海报上只会是一个个孤零零的反引号
        return {
            title: title.replace(/`/g, '') || '文章标题',
            summary: summary.replace(/`/g, ''),
            date: date,
            url: articleHref ? articleHref.href : window.location.href,
            cover: info.cover || '',
            category: (info.category || '').split(',')[0].trim(),
            tags: (info.tags || '').split(',').map(function (tag) {
                return tag.trim();
            }).filter(Boolean).slice(0, 4),
            readTime: readTime,
            words: words
        };
    }

    // 七牛上的封面按海报需要的宽度取；别的站的图带上跨域请求试一次，对方不给跨域头就加载失败、走渐变底（不会把画布污染掉）
    function posterCoverUrl(url) {
        var cover = (url || '').trim();
        if (!cover) return '';
        if (/[?&]imageMogr2\//i.test(cover)) {
            // 海报上的封面画出来是 630 个设备像素宽：取 640 宽、质量 80，比 720 宽 / 85 平均小三分之一
            return cover.replace(/^http:/i, 'https:').split('?')[0]
                + '?imageMogr2/thumbnail/640x/quality/80/format/jpg/ignore-error/1';
        }
        return /^(https:\/\/|\/[^\/])/i.test(cover) ? cover : '';
    }

    // 同一张图只下一次：生成海报时等它（最多 6 秒），没等到也不取消，关了再开就能用上；下载失败才丢掉、下次重试
    var posterImages = {};

    function fetchPosterImage(src) {
        if (!posterImages[src]) {
            posterImages[src] = new Promise(function (resolve) {
                var image = new Image();
                image.crossOrigin = 'anonymous';
                image.onload = function () {
                    resolve(image.naturalWidth ? image : null);
                };
                image.onerror = function () {
                    delete posterImages[src];
                    resolve(null);
                };
                image.src = src;
            });
        }
        return posterImages[src];
    }

    function loadPosterImage(src) {
        if (!src) return Promise.resolve(null);
        return Promise.race([fetchPosterImage(src), new Promise(function (resolve) {
            window.setTimeout(function () {
                resolve(null);
            }, 6000);
        })]);
    }

    // 指针移到、手指按到、键盘移到分享按钮上就开始下封面和头像，点开时多半已经在路上了
    function prefetchPosterImages() {
        var modal = document.getElementById('shareImageModal');
        var cover = posterCoverUrl(modal && modal.dataset ? modal.dataset.cover : '');
        if (cover) fetchPosterImage(cover);
        fetchPosterImage(POSTER_AVATAR);
    }

    ['shareBtn', 'desktopShareBtn'].forEach(function (id) {
        var button = document.getElementById(id);
        if (!button) return;
        ['pointerenter', 'touchstart', 'focus'].forEach(function (type) {
            button.addEventListener(type, prefetchPosterImages, {passive: true});
        });
    });

    // 画整张海报，返回二维码的位置（二维码异步生成，由调用方贴上去）
    function drawPoster(ctx, width, height, data, cover, avatar) {
        // 底：流萤的天蓝 → 薰衣草 → 蜜桃，加两团淡淡的光
        var background = ctx.createLinearGradient(0, 0, width, height);
        background.addColorStop(0, '#e4eafd');
        background.addColorStop(.55, '#eeeafb');
        background.addColorStop(1, '#fbe9ef');
        ctx.fillStyle = background;
        ctx.fillRect(0, 0, width, height);
        drawPosterGlow(ctx, width - 40, 36, 190, 'rgba(125, 152, 245, .30)');
        drawPosterGlow(ctx, 30, height - 40, 210, 'rgba(236, 160, 174, .24)');

        // 票根形状的白卡：撕线两端各挖一个半圆
        var card = {x: 18, y: 18, w: width - 36, h: height - 36, r: 20};
        var stubH = 128;
        var tearY = card.y + card.h - stubH;
        var notch = 9;

        ctx.save();
        ctx.shadowColor = 'rgba(40, 52, 96, .16)';
        ctx.shadowBlur = 30;
        ctx.shadowOffsetY = 12;
        ctx.fillStyle = '#ffffff';
        ticketPath(ctx, card.x, card.y, card.w, card.h, card.r, tearY, notch);
        ctx.fill();
        ctx.restore();

        ctx.save();
        ticketPath(ctx, card.x, card.y, card.w, card.h, card.r, tearY, notch);
        ctx.clip();
        ctx.fillStyle = '#f6f7fc';
        ctx.fillRect(card.x, tearY, card.w, stubH);
        ctx.restore();

        ctx.save();
        ctx.strokeStyle = '#dde2ee';
        ctx.lineWidth = 1;
        ctx.setLineDash([5, 5]);
        ctx.beginPath();
        ctx.moveTo(card.x + notch + 9, tearY + .5);
        ctx.lineTo(card.x + card.w - notch - 9, tearY + .5);
        ctx.stroke();
        ctx.restore();

        // 封面
        var box = {x: card.x + 12, y: card.y + 12, w: card.w - 24, h: 176, r: 14};
        ctx.save();
        roundRect(ctx, box.x, box.y, box.w, box.h, box.r);
        ctx.clip();
        if (cover) {
            drawImageCover(ctx, cover, box.x, box.y, box.w, box.h);
        } else {
            drawPosterCoverFallback(ctx, box);
        }
        // 照片底部压暗一点，分类胶囊才不会被亮色的图吃掉；渐变底本身够浅，再压会发灰
        if (cover && data.category) {
            var shade = ctx.createLinearGradient(0, box.y + box.h * .5, 0, box.y + box.h);
            shade.addColorStop(0, 'rgba(15, 23, 42, 0)');
            shade.addColorStop(1, 'rgba(15, 23, 42, .36)');
            ctx.fillStyle = shade;
            ctx.fillRect(box.x, box.y, box.w, box.h);
        }
        ctx.restore();

        if (data.category) {
            ctx.font = '600 11px ' + POSTER_FONT;
            var category = ctx.measureText(data.category).width > box.w - 60
                ? fitCanvasText(ctx, data.category, box.w - 60, '…') : data.category;
            var chipW = Math.ceil(ctx.measureText(category).width) + 30;
            var chipX = box.x + 12;
            var chipY = box.y + box.h - 12 - 24;
            ctx.fillStyle = 'rgba(255, 255, 255, .94)';
            roundRect(ctx, chipX, chipY, chipW, 24, 12);
            ctx.fill();
            ctx.fillStyle = '#7d98f5';
            ctx.beginPath();
            ctx.arc(chipX + 12, chipY + 12, 3, 0, Math.PI * 2);
            ctx.fill();
            ctx.fillStyle = '#1f2a44';
            ctx.textBaseline = 'middle';
            ctx.fillText(category, chipX + 20, chipY + 12.5);
            ctx.textBaseline = 'alphabetic';
        }

        // 日期 · 阅读时长 · 字数
        var x = box.x + 2;
        var w = box.w - 4;
        var meta = [data.date];
        if (data.readTime) meta.push(data.readTime + ' 分钟');
        if (data.words) meta.push(data.words >= 10000 ? (Math.round(data.words / 1000) / 10) + ' 万字' : data.words + ' 字');
        ctx.fillStyle = '#8a94a8';
        ctx.font = '500 11px ' + POSTER_FONT;
        ctx.fillText(meta.join('  ·  '), x, box.y + box.h + 26);

        // 标题：最多三行
        var titleLineHeight = 30;
        var titleTop = box.y + box.h + 57;
        ctx.fillStyle = '#101828';
        ctx.font = '700 21px ' + POSTER_FONT;
        var titleLines = breakPosterLines(ctx, data.title, w, 3);
        titleLines.forEach(function (line, index) {
            ctx.fillText(line, x, titleTop + index * titleLineHeight);
        });
        var titleBottom = titleTop + (titleLines.length - 1) * titleLineHeight;

        // 标签贴在撕线上方，摘要占标题和标签之间剩下的地方
        var chipH = 22;
        var tagsY = tearY - 18 - chipH;
        var summaryLimit = data.tags.length ? tagsY - 14 : tearY - 22;
        if (data.summary) {
            var summaryLineHeight = 21;
            var summaryTop = titleBottom + 30;
            var summaryMaxLines = Math.min(6, Math.floor((summaryLimit - summaryTop - 5) / summaryLineHeight) + 1);
            if (summaryMaxLines > 0) {
                ctx.font = '13px ' + POSTER_FONT;
                var summaryLines = breakPosterLines(ctx, data.summary, w - 13, summaryMaxLines);
                var bar = ctx.createLinearGradient(0, summaryTop - 13, 0, summaryTop + summaryLines.length * summaryLineHeight);
                bar.addColorStop(0, '#7d98f5');
                bar.addColorStop(1, '#c89ce2');
                ctx.fillStyle = bar;
                roundRect(ctx, x, summaryTop - 13, 3, (summaryLines.length - 1) * summaryLineHeight + 18, 1.5);
                ctx.fill();
                ctx.fillStyle = '#4b5565';
                summaryLines.forEach(function (line, index) {
                    ctx.fillText(line, x + 13, summaryTop + index * summaryLineHeight);
                });
            }
        }

        if (data.tags.length) {
            ctx.font = '600 11px ' + POSTER_FONT;
            var tagX = x;
            data.tags.forEach(function (tag) {
                var label = '# ' + tag;
                var tagW = Math.ceil(ctx.measureText(label).width) + 18;
                if (tagX + tagW > x + w) return;
                ctx.fillStyle = '#eef2fd';
                roundRect(ctx, tagX, tagsY, tagW, chipH, 11);
                ctx.fill();
                ctx.fillStyle = '#5165ae';
                ctx.textBaseline = 'middle';
                ctx.fillText(label, tagX + 9, tagsY + chipH / 2 + .5);
                ctx.textBaseline = 'alphabetic';
                tagX += tagW + 6;
            });
        }

        // 票根：头像、站名、扫码提示；二维码在右边
        var avatarSize = 44;
        var avatarX = card.x + 20;
        var avatarY = tearY + 22;
        ctx.save();
        ctx.beginPath();
        ctx.arc(avatarX + avatarSize / 2, avatarY + avatarSize / 2, avatarSize / 2, 0, Math.PI * 2);
        ctx.clip();
        if (avatar) {
            drawImageCover(ctx, avatar, avatarX, avatarY, avatarSize, avatarSize);
        } else {
            var avatarFill = ctx.createLinearGradient(avatarX, avatarY, avatarX + avatarSize, avatarY + avatarSize);
            avatarFill.addColorStop(0, '#7d98f5');
            avatarFill.addColorStop(1, '#c89ce2');
            ctx.fillStyle = avatarFill;
            ctx.fillRect(avatarX, avatarY, avatarSize, avatarSize);
            ctx.fillStyle = '#ffffff';
            ctx.font = '700 19px ' + POSTER_FONT;
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillText('召', avatarX + avatarSize / 2, avatarY + avatarSize / 2 + 1);
            ctx.textAlign = 'left';
            ctx.textBaseline = 'alphabetic';
        }
        ctx.restore();
        ctx.strokeStyle = 'rgba(255, 255, 255, .9)';
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.arc(avatarX + avatarSize / 2, avatarY + avatarSize / 2, avatarSize / 2, 0, Math.PI * 2);
        ctx.stroke();

        var nameX = avatarX + avatarSize + 12;
        ctx.fillStyle = '#101828';
        ctx.font = '700 15px ' + POSTER_FONT;
        ctx.fillText('Mayday', nameX, tearY + 40);
        ctx.fillStyle = '#8a94a8';
        ctx.font = '500 11px ' + POSTER_FONT;
        ctx.fillText('example.com', nameX, tearY + 59);

        var cta = '扫码阅读全文  →';
        ctx.font = '700 12px ' + POSTER_FONT;
        var ctaW = Math.ceil(ctx.measureText(cta).width) + 24;
        var ctaY = tearY + 80;
        ctx.fillStyle = '#e7ecfd';
        roundRect(ctx, avatarX, ctaY, ctaW, 26, 13);
        ctx.fill();
        ctx.fillStyle = '#4d68d2';
        ctx.textBaseline = 'middle';
        ctx.fillText(cta, avatarX + 12, ctaY + 13.5);
        ctx.textBaseline = 'alphabetic';

        var qrSize = 88;
        var qrX = card.x + card.w - 22 - qrSize;
        var qrY = tearY + 20;
        ctx.save();
        ctx.shadowColor = 'rgba(40, 52, 96, .08)';
        ctx.shadowBlur = 10;
        ctx.shadowOffsetY = 3;
        ctx.fillStyle = '#ffffff';
        roundRect(ctx, qrX - 7, qrY - 7, qrSize + 14, qrSize + 14, 12);
        ctx.fill();
        ctx.restore();
        ctx.strokeStyle = '#e3e7f1';
        ctx.lineWidth = 1;
        roundRect(ctx, qrX - 6.5, qrY - 6.5, qrSize + 13, qrSize + 13, 11.5);
        ctx.stroke();

        return {x: qrX, y: qrY, size: qrSize};
    }

    function drawPosterGlow(ctx, x, y, radius, color) {
        var glow = ctx.createRadialGradient(x, y, 0, x, y, radius);
        glow.addColorStop(0, color);
        glow.addColorStop(1, 'rgba(255, 255, 255, 0)');
        ctx.fillStyle = glow;
        ctx.fillRect(x - radius, y - radius, radius * 2, radius * 2);
    }

    // 没有封面（或取不到）：渐变底 + 点阵 + 一枚大引号
    function drawPosterCoverFallback(ctx, box) {
        var fill = ctx.createLinearGradient(box.x, box.y, box.x + box.w, box.y + box.h);
        fill.addColorStop(0, '#8ea6f7');
        fill.addColorStop(.55, '#b3a5f0');
        fill.addColorStop(1, '#eaa7c3');
        ctx.fillStyle = fill;
        ctx.fillRect(box.x, box.y, box.w, box.h);
        ctx.fillStyle = 'rgba(255, 255, 255, .2)';
        for (var dotY = box.y + 10; dotY < box.y + box.h; dotY += 16) {
            for (var dotX = box.x + 10; dotX < box.x + box.w; dotX += 16) {
                ctx.beginPath();
                ctx.arc(dotX, dotY, 1.1, 0, Math.PI * 2);
                ctx.fill();
            }
        }
        ctx.fillStyle = 'rgba(255, 255, 255, .5)';
        ctx.font = '700 120px Georgia, "Times New Roman", serif';
        ctx.fillText('“', box.x + 18, box.y + 112);
    }

    // 等比铺满（object-fit: cover）
    function drawImageCover(ctx, image, x, y, w, h) {
        var scale = Math.max(w / image.naturalWidth, h / image.naturalHeight);
        var sourceW = w / scale;
        var sourceH = h / scale;
        ctx.drawImage(image, (image.naturalWidth - sourceW) / 2, (image.naturalHeight - sourceH) / 2, sourceW, sourceH, x, y, w, h);
    }

    // 撕线两端挖半圆的票根轮廓
    function ticketPath(ctx, x, y, w, h, r, notchY, notchR) {
        ctx.beginPath();
        ctx.moveTo(x + r, y);
        ctx.lineTo(x + w - r, y);
        ctx.quadraticCurveTo(x + w, y, x + w, y + r);
        ctx.lineTo(x + w, notchY - notchR);
        ctx.arc(x + w, notchY, notchR, -Math.PI / 2, Math.PI / 2, true);
        ctx.lineTo(x + w, y + h - r);
        ctx.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
        ctx.lineTo(x + r, y + h);
        ctx.quadraticCurveTo(x, y + h, x, y + h - r);
        ctx.lineTo(x, notchY + notchR);
        ctx.arc(x, notchY, notchR, Math.PI / 2, -Math.PI / 2, true);
        ctx.lineTo(x, y + r);
        ctx.quadraticCurveTo(x, y, x + r, y);
        ctx.closePath();
    }

    // 断行：英文单词、数字整个换行（以前逐字断，「849KB」会断成「849K / B」）；
    // 逗号句号这类不放行首（连同上一行最后一个字或英文词一起换下去），开括号开引号不留在行尾；超出行数的最后一行加省略号
    var POSTER_NO_LINE_START = '，。、；：？！）》」』】〕〉”’…—～·%,.;:?!)]}';
    var POSTER_NO_LINE_END = '（《「『【〔〈“‘([{';

    function breakPosterLines(ctx, text, maxWidth, maxLines) {
        var tokens = String(text || '').replace(/\s+/g, ' ').trim()
            .match(/[A-Za-z0-9@#][A-Za-z0-9_\-\u2010\u2011.\/+#%'@&]*| |[\s\S]/g) || [];
        var lines = [];
        var line = '';

        function fits(value) {
            return ctx.measureText(value).width <= maxWidth;
        }

        function pushLine() {
            lines.push(line.replace(/ +$/, ''));
            line = '';
        }

        tokens.forEach(function (token) {
            if (token === ' ') {
                if (line) line += ' ';
                return;
            }
            if (fits(line + token)) {
                line += token;
                return;
            }
            if (line && POSTER_NO_LINE_START.indexOf(token) >= 0) {
                // 往回跳过行尾的空格和同样不能放行首的标点（「DLL ”。」这种），找到前面那个字 / 英文词，连同后面的一起换下去
                var head = line.replace(/ +$/, '');
                var cut = head.length;
                while (cut > 0 && POSTER_NO_LINE_START.indexOf(head.charAt(cut - 1)) >= 0) cut--;
                var unit = head.slice(0, cut).match(/(?:[A-Za-z0-9@#][A-Za-z0-9_\-\u2010\u2011.\/+#%'@&]*|[^ ])$/);
                // 那个字 / 词前面紧挨着的开括号、开引号也一起换下去（「整数(」「atoi)」这种）
                var start = unit ? cut - unit[0].length : 0;
                while (start > 0 && POSTER_NO_LINE_END.indexOf(line.charAt(start - 1)) >= 0) start--;
                if (start > 0) {
                    var moved = line.slice(start);
                    line = line.slice(0, start);
                    pushLine();
                    line = moved + token;
                    return;
                }
                // 整行就是一个「(长词)」、前面没有可以换下去的字：这一个标点挂在行尾，不为它把词拆开
                // （全角标点的笔画在左半边，挂出去的部分还在卡片留白里）
                line += token;
                return;
            }
            if (line) {
                // 行尾的开括号、开引号跟下一行走；整行只剩开括号（后面是一行放不下的长词）时不单独成行，留着和长词连在一起拆
                line = line.replace(/ +$/, '');
                var keep = line.length;
                while (keep > 0 && POSTER_NO_LINE_END.indexOf(line.charAt(keep - 1)) >= 0) keep--;
                if (keep > 0) {
                    var carry = line.slice(keep);
                    line = line.slice(0, keep);
                    pushLine();
                    line = carry;
                }
            }
            // 一整行都放不下的长词（网址、包名、长常量）只能拆：尽量在 / . 后面断，其次 _ -，都不行才按字
            while (!fits(line + token)) {
                var take = 0;
                while (take < token.length && fits(line + token.slice(0, take + 1))) take++;
                var soft = Math.max(token.lastIndexOf('/', take - 1), token.lastIndexOf('.', take - 1));
                if (soft + 1 < take / 2) soft = Math.max(token.lastIndexOf('_', take - 1), token.lastIndexOf('-', take - 1));
                if (soft > 0 && soft + 1 >= take / 2) take = soft + 1;
                if (take === 0 && !line) take = 1;
                line += token.slice(0, take);
                token = token.slice(take);
                pushLine();
            }
            line += token;
        });
        if (line) pushLine();

        if (lines.length > maxLines) {
            // 省略号前不留逗号句号、开引号开括号（「Erlang/OTP，…」「会报“…」）
            var trailing = /[\s，。、；：,.;:!?！？…—（《「『【〔〈“‘(\[{]+$/;
            var last = lines[maxLines - 1];
            while (last && !fits(last.replace(trailing, '') + '…')) last = last.slice(0, -1);
            lines = lines.slice(0, maxLines);
            lines[maxLines - 1] = last.replace(trailing, '') + '…';
        }
        return lines;
    }

    function fitCanvasText(ctx, text, maxWidth, suffix) {
        var fitted = text || '';
        var end = suffix || '';
        while (fitted && ctx.measureText(fitted + end).width > maxWidth) {
            fitted = fitted.substring(0, fitted.length - 1);
        }
        return fitted + end;
    }

    // 绘制圆角矩形
    function roundRect(ctx, x, y, width, height, radius) {
        ctx.beginPath();
        ctx.moveTo(x + radius, y);
        ctx.lineTo(x + width - radius, y);
        ctx.quadraticCurveTo(x + width, y, x + width, y + radius);
        ctx.lineTo(x + width, y + height - radius);
        ctx.quadraticCurveTo(x + width, y + height, x + width - radius, y + height);
        ctx.lineTo(x + radius, y + height);
        ctx.quadraticCurveTo(x, y + height, x, y + height - radius);
        ctx.lineTo(x, y + radius);
        ctx.quadraticCurveTo(x, y, x + radius, y);
        ctx.closePath();
    }

    var shareReturnFocus = null;

    // 显示分享图片弹窗
    function showShareImageModal() {
        var modal = document.getElementById('shareImageModal');
        var previewShell = document.getElementById('shareImagePreviewShell');
        var downloadBtn = document.getElementById('downloadImageBtn');
        var downloadLabel = downloadBtn ? downloadBtn.querySelector('span') : null;

        if (previewShell) {
            previewShell.classList.add('is-loading');
        }
        if (downloadBtn) {
            downloadBtn.disabled = true;
        }
        if (downloadLabel) {
            downloadLabel.textContent = '正在生成';
        }

        // 键盘回车/空格触发的 click，detail 是 0：只有这种情况把焦点移进弹窗（以前留在页面上的分享按钮，Tab 要先走完整页）；
        // 鼠标、触屏点开的不动焦点，免得关闭按钮上冒出焦点框
        var openEvent = window.event;
        var openedByKeyboard = !!(openEvent && openEvent.type === 'click' && openEvent.detail === 0);
        shareReturnFocus = openedByKeyboard ? document.activeElement : null;
        modal.style.display = 'flex';
        modal.setAttribute('aria-hidden', 'false');
        var closeShareBtn = document.getElementById('closeShareModalBtn');
        if (openedByKeyboard && closeShareBtn) {
            closeShareBtn.focus({preventScroll: true});
        }

        var canvas = document.getElementById('shareImageCanvas');
        var poster = document.getElementById('shareImagePreviewImg');
        if (poster) poster.style.display = 'none';
        canvas.style.display = '';

        // 先让弹窗和「正在生成卡片」画出来，下一帧再画海报：同步排版、画字放在点击这一帧里，
        // 低端手机上点了要停顿三四百毫秒弹窗才出来（CPU 降速 4 倍实测 368 ms）
        window.requestAnimationFrame(function () {
            window.setTimeout(function () {
                generateShareImage().then(showPosterImage).finally(function () {
                    if (previewShell) {
                        previewShell.classList.remove('is-loading');
                    }
                    if (downloadBtn) {
                        downloadBtn.disabled = false;
                    }
                    if (downloadLabel) {
                        downloadLabel.textContent = '保存图片';
                    }
                });
            }, 0);
        });
    }

    // 生成好的海报换成 <img> 显示：canvas 在微信里长按没有「保存图片」，「保存图片」按钮靠的 <a download> 微信也不支持，
    // 换成图片后手机上长按就能保存或发给朋友（样式和 #shareImageCanvas 写在同一条规则里）
    function showPosterImage(canvas) {
        // 生成期间弹窗被关掉又打开过：旧的这次交出 null，等新的那次
        if (!canvas) return;
        var poster = document.getElementById('shareImagePreviewImg');
        if (!poster) {
            poster = document.createElement('img');
            poster.id = 'shareImagePreviewImg';
            poster.alt = '文章分享卡片';
            canvas.parentNode.insertBefore(poster, canvas.nextSibling);
        }
        try {
            poster.src = canvas.toDataURL('image/png');
        } catch (e) {
            return;
        }
        poster.style.display = '';
        canvas.style.display = 'none';
    }

    // 关闭分享图片弹窗
    function closeShareImageModal() {
        var modal = document.getElementById('shareImageModal');
        modal.style.display = 'none';
        modal.setAttribute('aria-hidden', 'true');
        if (shareReturnFocus && shareReturnFocus.isConnected && typeof shareReturnFocus.focus === 'function') {
            shareReturnFocus.focus({preventScroll: true});
        }
        shareReturnFocus = null;
    }

    // 下载分享图片
    function downloadShareImage() {
        // 微信内置浏览器不支持 <a download>，点了没有任何反应：提示长按上面的图片保存
        if (/MicroMessenger/i.test(navigator.userAgent)) {
            var label = document.querySelector('#downloadImageBtn span');
            if (label) {
                label.textContent = '请长按图片保存';
                window.setTimeout(function () { label.textContent = '保存图片'; }, 2400);
            }
            return;
        }
        var canvas = document.getElementById('shareImageCanvas');
        var link = document.createElement('a');
        link.download = '分享卡片.png';
        link.href = canvas.toDataURL('image/png');
        link.click();
    }

    var copyShareFeedbackTimer = null;

    function setCopyShareFeedback(state) {
        var button = document.getElementById('copyShareLinkBtn');
        if (!button) return;

        var icon = button.querySelector('i');
        var label = button.querySelector('span');
        var success = state === 'success';

        window.clearTimeout(copyShareFeedbackTimer);
        button.classList.remove('is-success', 'is-error');
        button.classList.add(success ? 'is-success' : 'is-error');
        button.disabled = true;

        if (icon) {
            icon.className = success ? 'fas fa-check' : 'fas fa-exclamation-circle';
        }
        if (label) {
            label.textContent = success ? '已复制' : '复制失败';
        }

        copyShareFeedbackTimer = window.setTimeout(function () {
            button.classList.remove('is-success', 'is-error');
            button.disabled = false;
            if (icon) icon.className = 'fas fa-link';
            if (label) label.textContent = '复制链接';
        }, 2000);
    }

    // 复制链接功能，只在按钮上展示两秒结果
    function copyArticleLink() {
        var obj = document.getElementById("articleHref");
        if (!obj) {
            setCopyShareFeedback('error');
            return;
        }

        setCopyShareFeedback('success');

        if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(obj.href).catch(function () {
                if (!fallbackCopy(obj.href)) {
                    setCopyShareFeedback('error');
                }
            });
        } else if (!fallbackCopy(obj.href)) {
            setCopyShareFeedback('error');
        }
    }

    // 备用复制方法
    function fallbackCopy(text) {
        var input = document.createElement("input");
        document.body.appendChild(input);
        input.value = text;
        input.select();
        var copied = false;

        try {
            copied = document.execCommand("copy");
        } catch (err) {
            console.error('复制链接失败:', err);
        }
        input.remove();
        return copied;
    }

    // 绑定事件
    $("#shareBtn").click(function () {
        showShareImageModal();
    });

    $("#desktopShareBtn").click(function () {
        showShareImageModal();
    });

    $("#downloadImageBtn").click(function () {
        downloadShareImage();
    });

    $("#copyShareLinkBtn").click(function () {
        copyArticleLink();
    });

    $("#closeShareModalBtn").click(function () {
        closeShareImageModal();
    });

    // 点击背景关闭分享弹窗
    document.getElementById('shareImageModal').addEventListener('click', function (e) {
        if (e.target === this) {
            closeShareImageModal();
        }
    });

    document.addEventListener('keydown', function (e) {
        var modal = document.getElementById('shareImageModal');
        if (e.key === 'Escape' && modal && modal.getAttribute('aria-hidden') === 'false') {
            closeShareImageModal();
        }
    });

    // 确定按钮事件
    document.getElementById('alert-confirm').addEventListener('click', function () {
        const alertDiv = document.getElementById('custom-alert');
        alertDiv.querySelector('div').style.transform = 'scale(0.95)';
        alertDiv.querySelector('div').style.opacity = '0';

        setTimeout(() => {
            alertDiv.style.display = 'none';
        }, 300);
    });

    // 点击背景关闭弹窗
    document.getElementById('custom-alert').addEventListener('click', function (e) {
        if (e.target === this) {
            this.querySelector('div').style.transform = 'scale(0.95)';
            this.querySelector('div').style.opacity = '0';

            setTimeout(() => {
                this.style.display = 'none';
            }, 300);
        }
    });
