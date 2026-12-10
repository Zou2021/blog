/* 文章页、留言板共用的大图查看器（原 pinghsu-post-2.js 与 pinghsu-links-6.js 两份几乎一样的拷贝，2026-10-08 合并）。
   只有正文、评论 / 留言 / 回复正文里的图片点开放大（见 isPreviewTarget）；左右切换只在同一块内容里翻（见 previewScopeOf）。 */
// ==================== 图片查看器逻辑 ====================
    (function () {
        // 使用对象封装状态，避免全局变量冲突
        const lightboxState = {
            currentCommentImages: [],
            currentImageIndex: 0,
            scale: 1,
            offsetX: 0,
            offsetY: 0,
            isDragging: false,
            dragStartX: 0,
            dragStartY: 0,
            lastTouchDistance: 0,
            isMouseDragging: false,
            lastClickTime: 0,
            boundBody: null,
            keyboardBound: false,
            mouseDocumentBound: false,
            suppressClickUntil: 0,
            lastGestureScale: 1,
            originalLoadToken: 0
        };

        // 七牛图床的图在页面上是压缩过的缩略图（?imageMogr2/thumbnail/1080x/…，见 QiniuImageUrl），放大后看不清细节。
        // 点开大图时先显示已经加载好的缩略图，再在后台取原图（去掉处理参数），取到就替换（2026-10-06）。
        const ORIGINAL_IMAGE_HOSTS = ['media.example.com', 'assets.example.com'];

        function originalImageUrl(url) {
            if (!url) return url;
            try {
                const parsed = new URL(url, location.href);
                if (ORIGINAL_IMAGE_HOSTS.indexOf(parsed.hostname) < 0 || !/^\?imageMogr2\//.test(parsed.search)) {
                    return url;
                }
                return parsed.origin + parsed.pathname;
            } catch (error) {
                return url;
            }
        }

        // 原图或当前这张还在加载时，顶部居中显示一个小转圈；超过 400ms 才出现（已缓存的大图解码也要 200 多毫秒），免得一闪而过
        const LOADING_STYLE = '#lightbox .lightbox-loading{position:fixed;top:calc(20px + env(safe-area-inset-top,0px));left:50%;'
            + 'width:36px;height:36px;margin-left:-18px;border-radius:50%;background:rgba(0,0,0,.45);display:grid;place-items:center;'
            + 'pointer-events:none;opacity:0;transition:opacity .2s ease;z-index:3}'
            + '#lightbox .lightbox-loading.is-visible{opacity:1}'
            + '#lightbox .lightbox-loading::after{content:"";width:18px;height:18px;box-sizing:border-box;border-radius:50%;'
            + 'border:2px solid rgba(255,255,255,.35);border-top-color:#fff;animation:lightbox-loading-spin .8s linear infinite}'
            + '@keyframes lightbox-loading-spin{to{transform:rotate(360deg)}}'
            + '@media (prefers-reduced-motion: reduce){#lightbox .lightbox-loading::after{animation-duration:2.4s}}';
        let loadingTimer = 0;

        function loadingIndicator() {
            const lightbox = getLightbox();
            if (!lightbox) return null;
            if (!document.getElementById('lightboxLoadingStyle')) {
                const style = document.createElement('style');
                style.id = 'lightboxLoadingStyle';
                style.textContent = LOADING_STYLE;
                document.head.appendChild(style);
            }
            let el = document.getElementById('lightboxLoading');
            if (!el) {
                el = document.createElement('div');
                el.id = 'lightboxLoading';
                el.className = 'lightbox-loading';
                el.setAttribute('role', 'status');
                el.setAttribute('aria-label', '正在加载原图');
                lightbox.appendChild(el);
            }
            return el;
        }

        function setLoading(on) {
            clearTimeout(loadingTimer);
            const el = loadingIndicator();
            if (!el) return;
            if (on) {
                loadingTimer = setTimeout(function () { el.classList.add('is-visible'); }, 400);
            } else {
                el.classList.remove('is-visible');
            }
        }

        // 关掉、翻页时作废还没到的原图
        function cancelOriginalLoad() {
            lightboxState.originalLoadToken++;
            setLoading(false);
        }

        function showInLightbox(source) {
            const img = getLightboxImg();
            if (!img || !source) return;
            const preview = getImageSource(source);
            const original = originalImageUrl(source.getAttribute('src') || preview);
            const token = ++lightboxState.originalLoadToken;
            img.referrerPolicy = source.referrerPolicy || '';
            img.src = preview;
            const previewPending = !img.complete;
            if (!original || original === preview) {
                // 没有原图可换：只等这张自己加载完（翻到还没进过视口的图时）
                if (!previewPending) {
                    setLoading(false);
                    return;
                }
                setLoading(true);
                const settle = function () {
                    if (token === lightboxState.originalLoadToken) setLoading(false);
                };
                img.addEventListener('load', settle, { once: true });
                img.addEventListener('error', settle, { once: true });
                return;
            }
            setLoading(true);
            const loader = new Image();
            loader.referrerPolicy = source.referrerPolicy || '';
            loader.decoding = 'async';
            loader.onload = function () {
                // 先在后台解码完再换上：换的那一下不闪白、不卡主线程；尺寸比例相同，已放大拖动的位置保持
                const ready = loader.decode ? loader.decode().catch(function () {}) : Promise.resolve();
                ready.then(function () {
                    if (token !== lightboxState.originalLoadToken) return;
                    img.src = original;
                    setLoading(false);
                });
            };
            loader.onerror = function () {
                // 原图取不到就留着缩略图
                if (token === lightboxState.originalLoadToken) setLoading(false);
            };
            loader.src = original;
        }

        // 表情图片路径前缀（用于排除表情图片）
        const emojiPathPrefix = '/static/img/emoji/';

        // DOM 元素引用（使用函数延迟获取）
        function getLightbox() {
            return document.getElementById('lightbox');
        }

        function getLightboxImg() {
            return document.getElementById('lightboxImg');
        }

        function getPrevButton() {
            return document.getElementById('prevButton');
        }

        function getNextButton() {
            return document.getElementById('nextButton');
        }

        function getZoomInButton() {
            return document.getElementById('zoomIn');
        }

        function getZoomOutButton() {
            return document.getElementById('zoomOut');
        }

        function ensureLightboxInViewport() {
            const lightbox = getLightbox();
            if (!lightbox) return null;

            // 回复弹窗（z-index 9999、后插进 body）会把同样是 9999 的大图整个盖住：大图不是 body 的最后一个子节点就挪到最后
            if (lightbox.parentElement !== document.body || lightbox.nextElementSibling) {
                document.body.appendChild(lightbox);
            }

            lightbox.style.position = 'fixed';
            lightbox.style.top = '0';
            lightbox.style.right = '0';
            lightbox.style.bottom = '0';
            lightbox.style.left = '0';
            lightbox.style.width = '100vw';
            lightbox.style.height = '100dvh';
            lightbox.style.margin = '0';
            lightbox.style.zIndex = '2147483000';
            return lightbox;
        }

        function getImageSource(img) {
            return img.currentSrc ||
                img.getAttribute('data-original') ||
                img.getAttribute('data-src') ||
                img.getAttribute('src') ||
                img.src;
        }

        function isImageUrl(url) {
            if (!url) return false;
            return /\.(png|jpe?g|gif|webp|bmp|svg|avif)(\?.*)?(#.*)?$/i.test(url);
        }

        function isPreviewableImageLink(link, img) {
            if (!link) return false;
            var href = link.getAttribute('href') || '';
            var src = getImageSource(img) || '';
            if (isImageUrl(href)) return true;
            try {
                return src && new URL(href, location.href).href === new URL(src, location.href).href;
            } catch (error) {
                return false;
            }
        }

        function shouldIgnorePreviewImage(img) {
            return img.closest('#emoji-selector') ||
                img.classList.contains('delete-btn') ||
                img.id === 'lightboxImg' ||
                img.closest('.back-to-top') ||
                img.closest('.blog-music') ||
                img.closest('.avatar') ||
                img.closest('.actions') ||
                img.closest('#aiChatToggle') ||
                img.closest('.ai-chat-toggle') ||
                img.closest('.ai-chat-widget') ||
                img.closest('.ai-audit-toast') ||
                img.src.includes(emojiPathPrefix);
        }

        function closeLightbox() {
            cancelOriginalLoad();
            document.documentElement.classList.remove('lightbox-gesture-lock');
            const lightbox = getLightbox();
            if (lightbox) {
                lightbox.style.display = 'none';
            }
            // air-modal-open 不在这里摘：回复弹窗可能还开着。返回顶部脚本（back-to-top.js）按页面上还开着的弹层自己同步这个类
            lightboxState.currentCommentImages = [];
            lightboxState.currentImageIndex = 0;
            lightboxState.isDragging = false;
            lightboxState.isMouseDragging = false;
            lightboxState.lastTouchDistance = 0;
            document.body.classList.remove('lightbox-dragging');
        }

        // 初始化函数（确保只执行一次）
        function initLightbox() {
            if (window.lightboxInitialized) return;
            window.lightboxInitialized = true;

            function guardBrowserZoom(event){
                const box=getLightbox();if(!box||box.style.display!=='flex')return;
                if(event.type.indexOf('gesture')===0||event.touches&&event.touches.length>1||event.type==='wheel'&&event.ctrlKey){if(event.cancelable)event.preventDefault();}
                if(event.type==='gesturestart')lightboxState.lastGestureScale=event.scale||1;
                if(event.type==='gesturechange'&&lightboxState.lastTouchDistance===0&&event.scale>0){
                    lightboxState.scale=Math.max(0.1,Math.min(3,lightboxState.scale*event.scale/lightboxState.lastGestureScale));
                    lightboxState.lastGestureScale=event.scale;lightboxState.suppressClickUntil=Date.now()+500;updateTransform();enforceBoundaries();updateTransform();
                }
            }
            ['gesturestart','gesturechange','gestureend','touchstart','touchmove','wheel'].forEach(function(type){document.addEventListener(type,guardBrowserZoom,{capture:true,passive:false});});
            document.addEventListener('blog:navigation-start',closeLightbox);
            // 绑定事件监听
            setupEventListeners();
        }

        // 更新图片变换效果
        function updateTransform() {
            const img = getLightboxImg();
            if (img) {
                img.style.transform = `translate(${lightboxState.offsetX}px, ${lightboxState.offsetY}px) scale(${lightboxState.scale})`;
            }
        }

        // 重置变换效果
        function resetTransform() {
            lightboxState.scale = 1;
            lightboxState.offsetX = 0;
            lightboxState.offsetY = 0;
            updateTransform();
        }

        // 边界限制
        function enforceBoundaries() {
            const lightbox = getLightbox();
            const img = getLightboxImg();
            if (!lightbox || !img) return;

            const containerRect = lightbox.getBoundingClientRect();
            const imgRect = img.getBoundingClientRect();

            const scaledWidth = img.offsetWidth * lightboxState.scale;
            const scaledHeight = img.offsetHeight * lightboxState.scale;

            const maxOffsetX = Math.max(0, (scaledWidth - containerRect.width) / 2);
            const maxOffsetY = Math.max(0, (scaledHeight - containerRect.height) / 2);

            lightboxState.offsetX = Math.max(-maxOffsetX, Math.min(maxOffsetX, lightboxState.offsetX));
            lightboxState.offsetY = Math.max(-maxOffsetY, Math.min(maxOffsetY, lightboxState.offsetY));
        }

        // 显示上一张图片
        function showPrevImage() {
            if (lightboxState.currentImageIndex > 0) {
                lightboxState.currentImageIndex--;
                if (lightboxState.currentCommentImages.length) {
                    showInLightbox(lightboxState.currentCommentImages[lightboxState.currentImageIndex]);
                }
                resetTransform();
                updateNavButtons();
            }
        }

        // 显示下一张图片
        function showNextImage() {
            if (lightboxState.currentImageIndex < lightboxState.currentCommentImages.length - 1) {
                lightboxState.currentImageIndex++;
                if (lightboxState.currentCommentImages.length) {
                    showInLightbox(lightboxState.currentCommentImages[lightboxState.currentImageIndex]);
                }
                resetTransform();
                updateNavButtons();
            }
        }

        // 第几张 / 共几张，以及 #lightbox 上的 lightbox-has-nav（有翻页按钮时主题给图片四周多留出按钮的位置）
        function updateCounter() {
            const total = lightboxState.currentCommentImages.length;
            const lightbox = getLightbox();
            if (lightbox) lightbox.classList.toggle('lightbox-has-nav', total > 1);
            const counter = document.getElementById('lightboxCounter');
            if (!counter) return;
            counter.hidden = total <= 1;
            if (total <= 1) return;
            counter.querySelector('.lightbox-counter-index').textContent = String(lightboxState.currentImageIndex + 1);
            counter.querySelector('.lightbox-counter-total').textContent = String(total);
            counter.style.setProperty('--lightbox-progress', String((lightboxState.currentImageIndex + 1) / total));
        }

        // 更新导航按钮状态
        function updateNavButtons() {
            updateCounter();
            const prevButton = getPrevButton();
            const nextButton = getNextButton();
            if (!prevButton || !nextButton) return;

            if (lightboxState.currentCommentImages.length > 1) {
                prevButton.style.display = 'block';
                nextButton.style.display = 'block';

                const prevDisabled = lightboxState.currentImageIndex <= 0;
                const nextDisabled = lightboxState.currentImageIndex >= lightboxState.currentCommentImages.length - 1;

                prevButton.disabled = prevDisabled;
                nextButton.disabled = nextDisabled;

                prevButton.style.opacity = prevDisabled ? '0.3' : '1';
                nextButton.style.opacity = nextDisabled ? '0.3' : '1';

                prevButton.style.cursor = prevDisabled ? 'not-allowed' : 'pointer';
                nextButton.style.cursor = nextDisabled ? 'not-allowed' : 'pointer';
            } else {
                prevButton.style.display = 'none';
                nextButton.style.display = 'none';
            }
        }

        // 点开图片后左右切换的范围（2026-10-06）：正文里的图只在正文里翻；评论 / 留言里的图只在它所在的那一楼里翻
        // （楼主那条和它下面的全部回复——回复都平铺在楼主的 .replies-container 里）。系统表情不算，表情包、照片算；收起的回复里看不见的图不算。
        function previewScopeOf(img) {
            const article = img.closest('#article-content');
            if (article) return article;
            let floor = img.closest('.comment');
            while (floor && floor.parentElement && floor.parentElement.closest('.comment')) {
                floor = floor.parentElement.closest('.comment');
            }
            return floor || document.querySelector('.main-content');
        }

        // 能点开看大图的只有这些（2026-10-09 用户定的范围，白名单）：文章正文、评论 / 留言 / 回复正文里的图片和表情包；
        // 外加留言框里刚选、还没发出去的照片缩略图。头像、侧栏、弹幕墙、天气、分享海报、表情面板……一律不响应。
        // （Mermaid 流程图有自己的全屏查看，见 article-mermaid.js。）以前是黑名单，页面上新加的图默认都能点开。
        function isPreviewTarget(img) {
            if (img.closest('#article-content')) return true;
            if (img.closest('.comment-photo-strip')) return true;
            return !!img.closest('.comment .comment-content');
        }

        // 事件处理：图片点击
        function handleImageClick(event) {
            if (event.target.tagName !== 'IMG') return;
            const targetImage = event.target;
            const imageLink = targetImage.closest('a');

            // 不在范围内的、系统表情等不需要放大的图片
            if (!isPreviewTarget(targetImage) || shouldIgnorePreviewImage(targetImage)) {
                return;
            }

            if (imageLink && !isPreviewableImageLink(imageLink, targetImage)) {
                return;
            }

            event.preventDefault();
            event.stopPropagation();

            // 收集整个页面中的所有图片
            lightboxState.currentCommentImages = [];
            lightboxState.currentImageIndex = 0;

            const imageSet = new Set();

            // 留言框里刚选的照片（缩略图条，回复弹窗里的不在主内容区）：只在这几张之间翻，不混进正文和留言里的图片
            const photoStrip = targetImage.closest('.comment-photo-strip');
            const scope = previewScopeOf(targetImage);
            if (photoStrip) {
                photoStrip.querySelectorAll('.comment-photo-item img').forEach(img => imageSet.add(img));
            } else if (scope) {
                const images = Array.from(scope.querySelectorAll('img')).filter(img => {
                    return isPreviewTarget(img) &&
                        !img.classList.contains('emoji') &&
                        !img.classList.contains('avatar-img') &&
                        !img.closest('.comment-photo-strip') &&
                        !shouldIgnorePreviewImage(img) &&
                        (img === targetImage || img.getClientRects().length > 0);
                });
                images.forEach(img => imageSet.add(img));
            }

            lightboxState.currentCommentImages = Array.from(imageSet);

            // 找到当前点击的图片在数组中的位置
            for (let i = 0; i < lightboxState.currentCommentImages.length; i++) {
                if (lightboxState.currentCommentImages[i] === event.target) {
                    lightboxState.currentImageIndex = i;
                    break;
                }
            }

            // 设置大图显示
            const lightboxImg = getLightboxImg();
            if (lightboxImg) {
                // 外站图（CSDN 等）在正文里带 referrerpolicy="no-referrer" 才过得了防盗链，大图沿用同样的策略（在 showInLightbox 里）
                showInLightbox(targetImage);
                resetTransform();
                updateNavButtons();
            }

            // 显示lightbox
            const lightbox = ensureLightboxInViewport();
            if (lightbox) {
                lightbox.style.display = 'flex';
                document.documentElement.classList.add('lightbox-gesture-lock');
                document.body.classList.add('air-modal-open');
            }
        }

        // 绑定所有事件监听器
        function setupEventListeners() {
            // 上一页按钮
            const prevButton = getPrevButton();
            if (prevButton && prevButton.dataset.lightboxBound !== '1') {
                prevButton.dataset.lightboxBound = '1';
                prevButton.addEventListener('click', function (event) {
                    event.stopPropagation();
                    if (!prevButton.disabled) {
                        showPrevImage();
                    }
                });
            }

            // 下一页按钮
            const nextButton = getNextButton();
            if (nextButton && nextButton.dataset.lightboxBound !== '1') {
                nextButton.dataset.lightboxBound = '1';
                nextButton.addEventListener('click', function (event) {
                    event.stopPropagation();
                    if (!nextButton.disabled) {
                        showNextImage();
                    }
                });
            }

            // Lightbox背景关闭
            const lightbox = getLightbox();
            if (lightbox && lightbox.dataset.lightboxBound !== '1') {
                lightbox.dataset.lightboxBound = '1';
                lightbox.addEventListener('click', function (event) {
                    if (event.target === this || event.target === getLightboxImg()) {
                        if(Date.now()<lightboxState.suppressClickUntil){event.preventDefault();return;}
                        const currentTime = new Date().getTime();
                        const timeDiff = currentTime - lightboxState.lastClickTime;

                        if (timeDiff < 300 && timeDiff > 0) {
                            resetTransform();
                            lightboxState.lastClickTime = 0;
                            return;
                        }

                        lightboxState.lastClickTime = currentTime;

                        if (event.target === getLightboxImg()) {
                            return;
                        }

                        closeLightbox();
                    }
                });
            }

            // 图片滚轮缩放
            const lightboxImg = getLightboxImg();
            if (lightboxImg && lightboxImg.dataset.lightboxWheelBound !== '1') {
                lightboxImg.dataset.lightboxWheelBound = '1';
                lightboxImg.addEventListener('wheel', function (event) {
                    event.preventDefault();
                    const delta = Math.sign(event.deltaY);
                    lightboxState.scale = delta > 0 ? Math.max(0.1, lightboxState.scale - 0.1) : Math.min(3, lightboxState.scale + 0.1);
                    enforceBoundaries();
                    updateTransform();
                }, {passive: false});
            }

            // 放大按钮
            const zoomInButton = getZoomInButton();
            if (zoomInButton && zoomInButton.dataset.lightboxBound !== '1') {
                zoomInButton.dataset.lightboxBound = '1';
                zoomInButton.addEventListener('click', function (event) {
                    event.stopPropagation();
                    lightboxState.scale = Math.min(3, lightboxState.scale + 0.2);
                    enforceBoundaries();
                    updateTransform();
                });
            }

            // 缩小按钮
            const zoomOutButton = getZoomOutButton();
            if (zoomOutButton && zoomOutButton.dataset.lightboxBound !== '1') {
                zoomOutButton.dataset.lightboxBound = '1';
                zoomOutButton.addEventListener('click', function (event) {
                    event.stopPropagation();
                    lightboxState.scale = Math.max(0.1, lightboxState.scale - 0.2);
                    enforceBoundaries();
                    updateTransform();
                });
            }

            // 事件委托处理图片点击（使用document.body）
            if (lightboxState.boundBody !== document.body) {
                if (lightboxState.boundBody) {
                    lightboxState.boundBody.removeEventListener('click', handleImageClick);
                }
                document.body.addEventListener('click', handleImageClick);
                lightboxState.boundBody = document.body;
            }

            // 键盘导航支持
            if (!lightboxState.keyboardBound) {
                lightboxState.keyboardBound = true;
                document.addEventListener('keydown', function (event) {
                const lightbox = getLightbox();
                if (!lightbox) return;

                if (lightbox.style.display === 'flex') {
                    switch (event.key) {
                        case 'ArrowLeft':
                            if (lightboxState.currentImageIndex > 0) {
                                showPrevImage();
                            }
                            event.preventDefault();
                            break;
                        case 'ArrowRight':
                            if (lightboxState.currentImageIndex < lightboxState.currentCommentImages.length - 1) {
                                showNextImage();
                            }
                            event.preventDefault();
                            break;
                        case 'Escape':
                            closeLightbox();
                            event.preventDefault();
                            break;
                        case '0':
                            resetTransform();
                            event.preventDefault();
                            break;
                    }
                }
                });
            }

            // ====== 鼠标拖动功能 ======
            if (lightboxImg && lightboxImg.dataset.lightboxPointerBound !== '1') {
                lightboxImg.dataset.lightboxPointerBound = '1';
                // 鼠标按下开始拖动
                lightboxImg.addEventListener('mousedown', function (event) {
                    // 只在左键按下时触发
                    if (event.button === 0) {
                        lightboxState.isMouseDragging = true;
                        lightboxState.dragStartX = event.clientX - lightboxState.offsetX;
                        lightboxState.dragStartY = event.clientY - lightboxState.offsetY;
                        event.preventDefault(); // 防止文本选中

                        // 添加拖动中类名
                        document.body.classList.add('lightbox-dragging');
                    }
                });

                // 双击重置功能
                lightboxImg.addEventListener('dblclick', function (event) {
                    event.preventDefault();
                    event.stopPropagation();
                    resetTransform();
                });
            }

            // ====== 触摸拖动功能 ======
            if (lightboxImg && lightboxImg.dataset.lightboxTouchBound !== '1') {
                lightboxImg.dataset.lightboxTouchBound = '1';
                lightboxImg.addEventListener('touchstart', function (event) {
                    if (event.touches.length === 2) {
                        event.preventDefault();lightboxState.isDragging=false;lightboxState.suppressClickUntil=Date.now()+500;
                        const dx = event.touches[0].clientX - event.touches[1].clientX;
                        const dy = event.touches[0].clientY - event.touches[1].clientY;
                        lightboxState.lastTouchDistance = Math.sqrt(dx * dx + dy * dy);
                    } else if (event.touches.length === 1) {
                        lightboxState.isDragging = true;
                        lightboxState.dragStartX = event.touches[0].clientX - lightboxState.offsetX;
                        lightboxState.dragStartY = event.touches[0].clientY - lightboxState.offsetY;

                        // 添加拖动中类名
                        document.body.classList.add('lightbox-dragging');
                    }
                }, {passive: false});

                lightboxImg.addEventListener('touchmove', function (event) {
                    event.preventDefault();lightboxState.suppressClickUntil=Date.now()+500;

                    if (event.touches.length === 2) {
                        const dx = event.touches[0].clientX - event.touches[1].clientX;
                        const dy = event.touches[0].clientY - event.touches[1].clientY;
                        const touchDistance = Math.sqrt(dx * dx + dy * dy);

                        if(lightboxState.lastTouchDistance>0){
                            const old=lightboxState.scale;
                            const next=Math.max(0.1,Math.min(3,old*touchDistance/lightboxState.lastTouchDistance));
                            const viewport=getLightbox().getBoundingClientRect();
                            const x=(event.touches[0].clientX+event.touches[1].clientX)/2-viewport.left-viewport.width/2;
                            const y=(event.touches[0].clientY+event.touches[1].clientY)/2-viewport.top-viewport.height/2;
                            lightboxState.offsetX=x-(x-lightboxState.offsetX)*next/old;
                            lightboxState.offsetY=y-(y-lightboxState.offsetY)*next/old;
                            lightboxState.scale=next;updateTransform();enforceBoundaries();updateTransform();
                        }
                        lightboxState.lastTouchDistance = touchDistance;

                    } else if (event.touches.length === 1 && lightboxState.isDragging) {
                        lightboxState.offsetX = event.touches[0].clientX - lightboxState.dragStartX;
                        lightboxState.offsetY = event.touches[0].clientY - lightboxState.dragStartY;
                        enforceBoundaries();
                        updateTransform();
                    }
                }, {passive: false});

                lightboxImg.addEventListener('touchcancel', function(){lightboxState.isDragging=false;lightboxState.lastTouchDistance=0;lightboxState.suppressClickUntil=Date.now()+500;document.body.classList.remove('lightbox-dragging');});
                lightboxImg.addEventListener('touchend', function (event) {
                    lightboxState.isDragging = false;
                    lightboxState.lastTouchDistance = 0;
                    enforceBoundaries();
                    updateTransform();

                    if(event.touches&&event.touches.length===1){lightboxState.isDragging=true;lightboxState.dragStartX=event.touches[0].clientX-lightboxState.offsetX;lightboxState.dragStartY=event.touches[0].clientY-lightboxState.offsetY;}
                    // 移除拖动中类名
                    document.body.classList.remove('lightbox-dragging');
                });
            }

            // ====== 鼠标移动和释放处理 ======
            if (!lightboxState.mouseDocumentBound) {
                lightboxState.mouseDocumentBound = true;
                document.addEventListener('mousemove', function (event) {
                if (lightboxState.isMouseDragging) {
                    lightboxState.offsetX = event.clientX - lightboxState.dragStartX;
                    lightboxState.offsetY = event.clientY - lightboxState.dragStartY;
                    enforceBoundaries();
                    updateTransform();
                }
                });

                document.addEventListener('mouseup', function (event) {
                if (event.button === 0 && lightboxState.isMouseDragging) {
                    lightboxState.isMouseDragging = false;

                    // 移除拖动中类名
                    document.body.classList.remove('lightbox-dragging');
                }
                });
            }
        }

        if (document.readyState === 'loading') {
            document.addEventListener('DOMContentLoaded', initLightbox);
        } else {
            initLightbox();
        }
    })();
