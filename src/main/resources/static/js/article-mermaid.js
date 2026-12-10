// 版本写死。原来是 mermaid@11，jsdelivr 会解析成当时最新的 11.x，
// 等于线上渲染依赖第三方随时可能发布的新版本。
// 2026-09-23 起改用自己的七牛副本（assets.example.com，tools/upload-static-libs.sh 按 npm sha512 校验后上传）：
// 从国内服务器实测 jsDelivr 每个文件光首字节就要 0.8~1.1 秒，而 mermaid 要串行 import 27 个子文件。
// 不能放 media.example.com：子文件请求的 Referer 是 niu 自己，会被那边的防盗链拦掉。
const MERMAID_MODULE_URL =
    'https://cdn.jsdelivr.net/npm/mermaid@11.17.2/dist/mermaid.esm.min.mjs';

let mermaid = null;
let mermaidLoading = null;

/**
 * 按需加载 mermaid。
 *
 * <p>mermaid 连同它的 26 个 chunk 是 233 KB（解压 839 KB、27 个请求），
 * 而 497 篇文章里只有 33 篇有图表。原先写成顶层 import，模块一执行就下载，
 * 等于 93% 的文章页白下一整个 mermaid。</p>
 */
function loadMermaid() {
    if (mermaid) {
        return Promise.resolve(mermaid);
    }
    if (!mermaidLoading) {
        mermaidLoading = import(MERMAID_MODULE_URL).then(function (module) {
            mermaid = module.default || module;
            return mermaid;
        });
    }
    return mermaidLoading;
}

const ARTICLE_SELECTOR = '#article-content';
const EXPLICIT_MERMAID_CLASS = /(?:^|\s)(?:language-|lang-)?mermaid(?:\s|$)/i;
const PLAIN_LANGUAGE_CLASS = /(?:^|\s)(?:language-|lang-)?(?:text|txt|plain|plaintext)(?:\s|$)/i;
const themeRoot = document.documentElement;
const VIEWER_MIN_ZOOM = 0.5;
const VIEWER_MAX_ZOOM = 6;
const VIEWER_ZOOM_STEP = 0.25;
const VIEWER_DOUBLE_TAP_MS = 320;
const VIEWER_TAP_DISTANCE = 28;
const VIEWER_DRAG_THRESHOLD = 8;

let renderSequence = 0;
let renderQueue = Promise.resolve();
let observedTheme = themeRoot.getAttribute('data-blog-theme') || 'light';

const viewerState = {
    dialog: null,
    viewport: null,
    canvas: null,
    sourceFigure: null,
    returnFocus: null,
    pageScrollX: 0,
    pageScrollY: 0,
    pageScrollLock: null,
    scrollRestoreFrame: 0,
    naturalWidth: 1,
    naturalHeight: 1,
    fitScale: 1,
    zoom: 1,
    offsetX: 0,
    offsetY: 0,
    pointers: new Map(),
    dragging: false,
    lastPointerX: 0,
    lastPointerY: 0,
    pinchDistance: 0,
    pinchMidpoint: null,
    tapStart: null,
    gestureMoved: false,
    multiPointerGesture: false,
    lastTapAt: 0,
    lastTapX: 0,
    lastTapY: 0
};

function currentTheme() {
    return themeRoot.getAttribute('data-blog-theme') === 'dark' ? 'dark' : 'default';
}

/**
 * 纯 class 预检：这一页有没有活要干，不需要先把 mermaid 下下来。
 *
 * <p>判定复用 isMermaidCandidate 的第一条规则（EXPLICIT_MERMAID_CLASS），
 * 避免两处各写一套而走偏。已经渲染出来的图表也算——切换主题要重画。</p>
 *
 * <p>注意：这里不做 detectType 那层「丢了语言标记的纯文本块」兜底，
 * 那需要 mermaid 本体。实测 33 篇含图表的文章全部带 lang-mermaid 标记，
 * 没有一篇依赖兜底；而带无标记代码块的文章有 124 篇，真要兜底就等于
 * 给这 124 篇全都下一遍 mermaid，得不偿失。</p>
 */
function hasMermaidWork(article) {
    if (article.querySelector('.article-mermaid')) {
        return true;
    }
    const blocks = article.querySelectorAll('pre > code');
    for (let i = 0; i < blocks.length; i += 1) {
        if (EXPLICIT_MERMAID_CLASS.test(blocks[i].className || '')) {
            return true;
        }
    }
    return false;
}

function isMermaidCandidate(code) {
    const className = code.className || '';
    if (EXPLICIT_MERMAID_CLASS.test(className)) {
        return true;
    }

    // Legacy editor output can lose the fenced language and become plain text.
    // Ask Mermaid to identify only untyped/plain blocks; real code stays code.
    const hasLanguageClass = /(?:^|\s)(?:language-|lang-)[^\s]+/i.test(className);
    if (hasLanguageClass && !PLAIN_LANGUAGE_CLASS.test(className)) {
        return false;
    }

    if (!mermaid) {
        return false;
    }

    try {
        mermaid.detectType((code.textContent || '').trim());
        return true;
    } catch (ignored) {
        return false;
    }
}

function configureMermaid() {
    const dark = currentTheme() === 'dark';
    mermaid.initialize({
        startOnLoad: false,
        securityLevel: 'strict',
        theme: dark ? 'dark' : 'default',
        darkMode: dark,
        suppressErrorRendering: true,
        flowchart: {
            useMaxWidth: true,
            htmlLabels: true
        }
    });
}

function createViewer() {
    if (viewerState.dialog && viewerState.dialog.isConnected) {
        return viewerState.dialog;
    }

    const dialog = document.createElement('div');
    dialog.className = 'article-mermaid-viewer';
    dialog.hidden = true;
    dialog.setAttribute('role', 'dialog');
    dialog.setAttribute('aria-modal', 'true');
    dialog.setAttribute('aria-labelledby', 'article-mermaid-viewer-title');
    dialog.setAttribute('aria-describedby', 'article-mermaid-viewer-description');
    dialog.setAttribute('aria-hidden', 'true');
    // 没有关闭按钮（2026-10-09 用户要求和看大图一样：点空白处关闭、Esc 关闭），打开时焦点放在对话框本身
    dialog.tabIndex = -1;

    const title = document.createElement('div');
    title.id = 'article-mermaid-viewer-title';
    title.className = 'article-mermaid-viewer-title';
    title.textContent = '流程图全屏查看';

    const description = document.createElement('p');
    description.id = 'article-mermaid-viewer-description';
    description.className = 'article-mermaid-viewer-description';
    description.textContent = '双指缩放，拖动查看，双击恢复默认大小，点空白处关闭';

    const viewport = document.createElement('div');
    viewport.className = 'article-mermaid-viewer-viewport';
    viewport.setAttribute('aria-label', '可缩放的流程图');

    const canvas = document.createElement('div');
    canvas.className = 'article-mermaid-viewer-canvas';
    viewport.appendChild(canvas);

    dialog.appendChild(title);
    dialog.appendChild(description);
    dialog.appendChild(viewport);
    document.body.appendChild(dialog);

    viewerState.dialog = dialog;
    viewerState.viewport = viewport;
    viewerState.canvas = canvas;

    bindViewerEvents();
    return dialog;
}

function getSvgDimensions(svg) {
    const viewBox = svg.viewBox && svg.viewBox.baseVal;
    let width = viewBox && viewBox.width ? viewBox.width : parseFloat(svg.getAttribute('width'));
    let height = viewBox && viewBox.height ? viewBox.height : parseFloat(svg.getAttribute('height'));

    if (!Number.isFinite(width) || width <= 0 || !Number.isFinite(height) || height <= 0) {
        const rect = svg.getBoundingClientRect();
        width = rect.width || 1;
        height = rect.height || 1;
    }

    return {width: width, height: height};
}

function escapeRegularExpression(value) {
    return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function makeClonedSvgIdsUnique(svg) {
    const prefix = 'article-mermaid-viewer-' + Date.now() + '-' + (++renderSequence) + '-';
    const idMap = new Map();
    const elementsWithIds = Array.from(svg.querySelectorAll('[id]'));
    if (svg.id) {
        elementsWithIds.unshift(svg);
    }

    elementsWithIds.forEach(function (element) {
        const oldId = element.id;
        const newId = prefix + oldId;
        idMap.set(oldId, newId);
        element.id = newId;
    });

    if (!idMap.size) {
        return;
    }

    svg.querySelectorAll('style').forEach(function (style) {
        let cssText = style.textContent || '';
        idMap.forEach(function (newId, oldId) {
            cssText = cssText.replace(
                new RegExp('#' + escapeRegularExpression(oldId), 'g'),
                '#' + newId
            );
        });
        style.textContent = cssText;
    });

    svg.querySelectorAll('*').forEach(function (element) {
        Array.from(element.attributes || []).forEach(function (attribute) {
            let value = attribute.value;
            idMap.forEach(function (newId, oldId) {
                const escapedId = escapeRegularExpression(oldId);
                value = value
                    .replace(new RegExp('url\\(#' + escapedId + '\\)', 'g'), 'url(#' + newId + ')')
                    .replace(new RegExp('^#' + escapedId + '$'), '#' + newId);
            });
            if (value !== attribute.value) {
                element.setAttribute(attribute.name, value);
            }
        });
    });
}

function effectiveViewerScale() {
    return viewerState.fitScale * viewerState.zoom;
}

function clampViewerOffsets() {
    if (!viewerState.viewport) {
        return;
    }

    const scale = effectiveViewerScale();
    const displayedWidth = viewerState.naturalWidth * scale;
    const displayedHeight = viewerState.naturalHeight * scale;
    const maxOffsetX = Math.max(0, (displayedWidth - viewerState.viewport.clientWidth) / 2 + 24);
    const maxOffsetY = Math.max(0, (displayedHeight - viewerState.viewport.clientHeight) / 2 + 24);

    viewerState.offsetX = Math.max(-maxOffsetX, Math.min(maxOffsetX, viewerState.offsetX));
    viewerState.offsetY = Math.max(-maxOffsetY, Math.min(maxOffsetY, viewerState.offsetY));
}

function applyViewerTransform() {
    if (!viewerState.canvas) {
        return;
    }

    clampViewerOffsets();
    viewerState.canvas.style.transform =
        'translate(-50%, -50%) translate3d(' + viewerState.offsetX + 'px, ' +
        viewerState.offsetY + 'px, 0) scale(' + effectiveViewerScale() + ')';
    viewerState.canvas.classList.toggle('is-zoomed', viewerState.zoom > 1.001);
}

function setViewerZoom(nextZoom, clientX, clientY) {
    const previousScale = effectiveViewerScale();
    const clampedZoom = Math.max(VIEWER_MIN_ZOOM, Math.min(VIEWER_MAX_ZOOM, nextZoom));
    if (Math.abs(clampedZoom - viewerState.zoom) < 0.001) {
        return;
    }

    viewerState.zoom = clampedZoom;
    const nextScale = effectiveViewerScale();

    if (Number.isFinite(clientX) && Number.isFinite(clientY) && viewerState.viewport && previousScale > 0) {
        const rect = viewerState.viewport.getBoundingClientRect();
        const pointX = clientX - rect.left - rect.width / 2;
        const pointY = clientY - rect.top - rect.height / 2;
        const ratio = nextScale / previousScale;
        viewerState.offsetX = pointX - (pointX - viewerState.offsetX) * ratio;
        viewerState.offsetY = pointY - (pointY - viewerState.offsetY) * ratio;
    }

    applyViewerTransform();
}

function fitViewerToScreen() {
    if (!viewerState.viewport) {
        return;
    }

    const availableWidth = Math.max(1, viewerState.viewport.clientWidth - 48);
    const availableHeight = Math.max(1, viewerState.viewport.clientHeight - 48);
    viewerState.fitScale = Math.min(
        availableWidth / viewerState.naturalWidth,
        availableHeight / viewerState.naturalHeight
    );
    if (!Number.isFinite(viewerState.fitScale) || viewerState.fitScale <= 0) {
        viewerState.fitScale = 1;
    }
    viewerState.zoom = 1;
    viewerState.offsetX = 0;
    viewerState.offsetY = 0;
    applyViewerTransform();
}

function resetViewerPointers() {
    viewerState.pointers.clear();
    viewerState.dragging = false;
    viewerState.pinchDistance = 0;
    viewerState.pinchMidpoint = null;
    viewerState.tapStart = null;
    viewerState.gestureMoved = false;
    viewerState.multiPointerGesture = false;
    if (viewerState.viewport) {
        viewerState.viewport.classList.remove('is-dragging');
    }
}

function restorePageScrollPosition(scrollX, scrollY) {
    if (Math.abs(window.scrollX - scrollX) <= 1 && Math.abs(window.scrollY - scrollY) <= 1) {
        return;
    }

    const root = document.documentElement;
    const body = document.body;
    const rootScrollBehavior = root.style.scrollBehavior;
    const bodyScrollBehavior = body.style.scrollBehavior;
    root.style.scrollBehavior = 'auto';
    body.style.scrollBehavior = 'auto';
    window.scrollTo(scrollX, scrollY);
    root.style.scrollBehavior = rootScrollBehavior;
    body.style.scrollBehavior = bodyScrollBehavior;
}

function focusWithoutScrolling(element, scrollX, scrollY) {
    try {
        element.focus({preventScroll: true});
    } catch (ignored) {
        element.focus();
        restorePageScrollPosition(scrollX, scrollY);
    }
}

function closeMermaidViewer() {
    if (!viewerState.dialog || viewerState.dialog.hidden) {
        return;
    }

    const pageScrollX = viewerState.pageScrollX;
    const pageScrollY = viewerState.pageScrollY;
    const returnFocus = viewerState.returnFocus;

    viewerState.dialog.hidden = true;
    viewerState.dialog.setAttribute('aria-hidden', 'true');
    document.body.classList.remove('article-mermaid-viewer-open');
    if (window.PageScrollStability && viewerState.pageScrollLock) {
        window.PageScrollStability.release(viewerState.pageScrollLock);
        viewerState.pageScrollLock = null;
    }
    resetViewerPointers();
    viewerState.lastTapAt = 0;
    if (viewerState.canvas) {
        viewerState.canvas.replaceChildren();
        viewerState.canvas.style.transform = '';
    }
    viewerState.sourceFigure = null;

    if (returnFocus && returnFocus.isConnected) {
        focusWithoutScrolling(returnFocus, pageScrollX, pageScrollY);
    }
    viewerState.returnFocus = null;

    if (viewerState.scrollRestoreFrame) {
        cancelAnimationFrame(viewerState.scrollRestoreFrame);
    }
    viewerState.scrollRestoreFrame = requestAnimationFrame(function () {
        restorePageScrollPosition(pageScrollX, pageScrollY);
        viewerState.scrollRestoreFrame = 0;
    });
}

function openMermaidViewer(figure, trigger) {
    const sourceSvg = figure && figure.querySelector('.article-mermaid-stage svg');
    if (!sourceSvg) {
        return;
    }

    if (viewerState.scrollRestoreFrame) {
        cancelAnimationFrame(viewerState.scrollRestoreFrame);
        viewerState.scrollRestoreFrame = 0;
    }

    const dialog = createViewer();
    const dimensions = getSvgDimensions(sourceSvg);
    const clonedSvg = sourceSvg.cloneNode(true);
    makeClonedSvgIdsUnique(clonedSvg);
    clonedSvg.removeAttribute('aria-hidden');
    clonedSvg.setAttribute('role', 'img');
    clonedSvg.setAttribute('aria-label', figure.getAttribute('aria-label') || '文章流程图');
    clonedSvg.setAttribute('width', String(dimensions.width));
    clonedSvg.setAttribute('height', String(dimensions.height));
    clonedSvg.style.width = dimensions.width + 'px';
    clonedSvg.style.height = dimensions.height + 'px';
    clonedSvg.style.maxWidth = 'none';

    viewerState.canvas.replaceChildren(clonedSvg);
    viewerState.sourceFigure = figure;
    viewerState.returnFocus = trigger || document.activeElement;
    const pagePosition = window.PageScrollStability
        ? window.PageScrollStability.capture()
        : {x: window.scrollX, y: window.scrollY};
    viewerState.pageScrollX = pagePosition.x;
    viewerState.pageScrollY = pagePosition.y;
    if (window.PageScrollStability && !viewerState.pageScrollLock) {
        viewerState.pageScrollLock = window.PageScrollStability.acquire(
            'article-mermaid-viewer');
    }
    viewerState.naturalWidth = dimensions.width;
    viewerState.naturalHeight = dimensions.height;
    resetViewerPointers();

    dialog.hidden = false;
    dialog.setAttribute('aria-hidden', 'false');
    document.body.classList.add('article-mermaid-viewer-open');

    requestAnimationFrame(function () {
        fitViewerToScreen();
        dialog.focus({preventScroll: true});
    });
}

function pointerDistance(first, second) {
    return Math.hypot(second.x - first.x, second.y - first.y);
}

function pointerMidpoint(first, second) {
    return {
        x: (first.x + second.x) / 2,
        y: (first.y + second.y) / 2
    };
}

function bindViewerEvents() {
    const dialog = viewerState.dialog;
    const viewport = viewerState.viewport;
    if (!dialog || !viewport || dialog.dataset.bound === 'true') {
        return;
    }
    dialog.dataset.bound = 'true';

    dialog.addEventListener('click', function (event) {
        if (event.target === dialog) {
            closeMermaidViewer();
        }
    });

    viewport.addEventListener('wheel', function (event) {
        event.preventDefault();
        const direction = event.deltaY < 0 ? 1 : -1;
        setViewerZoom(viewerState.zoom + direction * VIEWER_ZOOM_STEP, event.clientX, event.clientY);
    }, {passive: false});

    function registerViewerTap(event) {
        const now = performance.now();
        const nearPreviousTap = Math.hypot(
            event.clientX - viewerState.lastTapX,
            event.clientY - viewerState.lastTapY
        ) <= VIEWER_TAP_DISTANCE;

        if (viewerState.lastTapAt > 0 &&
            now - viewerState.lastTapAt <= VIEWER_DOUBLE_TAP_MS &&
            nearPreviousTap) {
            viewerState.lastTapAt = 0;
            fitViewerToScreen();
            return;
        }

        viewerState.lastTapAt = now;
        viewerState.lastTapX = event.clientX;
        viewerState.lastTapY = event.clientY;
    }

    viewport.addEventListener('pointerdown', function (event) {
        if (event.button !== undefined && event.button !== 0 && event.pointerType === 'mouse') {
            return;
        }
        const firstPointer = viewerState.pointers.size === 0;
        viewport.setPointerCapture(event.pointerId);
        viewerState.pointers.set(event.pointerId, {x: event.clientX, y: event.clientY});
        if (firstPointer) {
            viewerState.tapStart = {
                pointerId: event.pointerId,
                x: event.clientX,
                y: event.clientY
            };
            viewerState.gestureMoved = false;
            viewerState.multiPointerGesture = false;
        }
        if (viewerState.pointers.size === 1) {
            viewerState.dragging = true;
            viewerState.lastPointerX = event.clientX;
            viewerState.lastPointerY = event.clientY;
            viewport.classList.add('is-dragging');
        } else if (viewerState.pointers.size === 2) {
            viewerState.multiPointerGesture = true;
            viewerState.tapStart = null;
            viewerState.lastTapAt = 0;
            const points = Array.from(viewerState.pointers.values());
            viewerState.dragging = false;
            viewerState.pinchDistance = pointerDistance(points[0], points[1]);
            viewerState.pinchMidpoint = pointerMidpoint(points[0], points[1]);
        }
        event.preventDefault();
    });

    viewport.addEventListener('pointermove', function (event) {
        if (!viewerState.pointers.has(event.pointerId)) {
            return;
        }
        viewerState.pointers.set(event.pointerId, {x: event.clientX, y: event.clientY});
        if (viewerState.tapStart && viewerState.tapStart.pointerId === event.pointerId &&
            Math.hypot(
                event.clientX - viewerState.tapStart.x,
                event.clientY - viewerState.tapStart.y
            ) > VIEWER_DRAG_THRESHOLD) {
            viewerState.gestureMoved = true;
        }

        if (viewerState.pointers.size === 2) {
            viewerState.multiPointerGesture = true;
            const points = Array.from(viewerState.pointers.values());
            const nextDistance = pointerDistance(points[0], points[1]);
            const nextMidpoint = pointerMidpoint(points[0], points[1]);
            if (viewerState.pinchDistance > 0) {
                const nextZoom = viewerState.zoom * (nextDistance / viewerState.pinchDistance);
                setViewerZoom(nextZoom, nextMidpoint.x, nextMidpoint.y);
            }
            if (viewerState.pinchMidpoint) {
                viewerState.offsetX += nextMidpoint.x - viewerState.pinchMidpoint.x;
                viewerState.offsetY += nextMidpoint.y - viewerState.pinchMidpoint.y;
                applyViewerTransform();
            }
            viewerState.pinchDistance = nextDistance;
            viewerState.pinchMidpoint = nextMidpoint;
        } else if (viewerState.dragging) {
            viewerState.offsetX += event.clientX - viewerState.lastPointerX;
            viewerState.offsetY += event.clientY - viewerState.lastPointerY;
            viewerState.lastPointerX = event.clientX;
            viewerState.lastPointerY = event.clientY;
            applyViewerTransform();
        }
        event.preventDefault();
    });

    function releasePointer(event, cancelled) {
        const isTap = !cancelled &&
            viewerState.pointers.size === 1 &&
            viewerState.tapStart &&
            viewerState.tapStart.pointerId === event.pointerId &&
            !viewerState.gestureMoved &&
            !viewerState.multiPointerGesture;
        viewerState.pointers.delete(event.pointerId);
        if (viewerState.pointers.size === 1) {
            const point = Array.from(viewerState.pointers.values())[0];
            viewerState.dragging = true;
            viewerState.lastPointerX = point.x;
            viewerState.lastPointerY = point.y;
            viewerState.pinchDistance = 0;
            viewerState.pinchMidpoint = null;
        } else if (viewerState.pointers.size === 0) {
            resetViewerPointers();
        }
        if (isTap) {
            // 点在流程图外面的空白处就关闭（和看大图点空白一样）；点在图上照旧：双击恢复默认大小
            if (isOutsideDiagram(event.clientX, event.clientY)) {
                closeMermaidViewer();
                return;
            }
            registerViewerTap(event);
        }
    }

    function isOutsideDiagram(x, y) {
        const canvas = viewerState.canvas;
        if (!canvas || !canvas.firstElementChild) {
            return true;
        }
        const rect = canvas.getBoundingClientRect();
        return x < rect.left || x > rect.right || y < rect.top || y > rect.bottom;
    }

    viewport.addEventListener('pointerup', function (event) {
        releasePointer(event, false);
    });
    viewport.addEventListener('pointercancel', function (event) {
        releasePointer(event, true);
    });
}

function handleViewerKeyboard(event) {
    if (!viewerState.dialog || viewerState.dialog.hidden) {
        return;
    }

    if (event.key === 'Escape') {
        event.preventDefault();
        closeMermaidViewer();
        return;
    }
    if (event.key === '+' || event.key === '=') {
        event.preventDefault();
        setViewerZoom(viewerState.zoom + VIEWER_ZOOM_STEP);
        return;
    }
    if (event.key === '-') {
        event.preventDefault();
        setViewerZoom(viewerState.zoom - VIEWER_ZOOM_STEP);
        return;
    }
    if (event.key === '0') {
        event.preventDefault();
        fitViewerToScreen();
        return;
    }

    const panStep = 48;
    if (event.key === 'ArrowLeft') viewerState.offsetX += panStep;
    else if (event.key === 'ArrowRight') viewerState.offsetX -= panStep;
    else if (event.key === 'ArrowUp') viewerState.offsetY += panStep;
    else if (event.key === 'ArrowDown') viewerState.offsetY -= panStep;
    else if (event.key === 'Tab') {
        const focusable = Array.from(viewerState.dialog.querySelectorAll('button:not([disabled])'));
        if (!focusable.length) return;
        const first = focusable[0];
        const last = focusable[focusable.length - 1];
        if (event.shiftKey && document.activeElement === first) {
            event.preventDefault();
            last.focus();
        } else if (!event.shiftKey && document.activeElement === last) {
            event.preventDefault();
            first.focus();
        }
        return;
    } else {
        return;
    }
    event.preventDefault();
    applyViewerTransform();
}

document.addEventListener('keydown', handleViewerKeyboard);
window.addEventListener('resize', function () {
    if (viewerState.dialog && !viewerState.dialog.hidden) {
        fitViewerToScreen();
    }
});

/*
 * 图表替换源码、渲染完成都会改变高度。Mermaid 要等模块下载完才开始画，读者往往已经往下读了，
 * 视口上方的图一长高，正在读的正文就被整段顶走（手机上实测 CLS 0.9）。
 *
 * 这里自己做滚动锚定：改动前记下视口顶部那个正文块的位置，改完在同一帧把滚动量补回去，
 * 浏览器还没来得及绘制，读者看不到跳动。原生 overflow-anchor 在窄屏 body 自己滚动时不生效，
 * 所以要手动判断滚动容器（见 blog-scroll-container-varies）。
 */
function pageScroller() {
    const body = document.body;
    const root = document.scrollingElement || document.documentElement;
    return body.scrollHeight > body.clientHeight + 1 && root.scrollHeight <= root.clientHeight + 1
        ? body
        : root;
}

function viewportAnchor(article) {
    const blocks = article.children;
    let straddling = null;
    for (let index = 0; index < blocks.length; index += 1) {
        const rect = blocks[index].getBoundingClientRect();
        if (rect.bottom <= 0) {
            continue;
        }
        if (rect.top >= window.innerHeight) {
            break;
        }
        // 优先取完整落在视口顶边之下的第一块。跨在顶边上的那块常常就是正在出图的图表：
        // 拿它当锚，源码块一被替换锚就脱离了文档，补偿跳过，下面正在读的段落被推走（实测 96px）。
        if (rect.top >= 0) {
            return {element: blocks[index], top: rect.top, edge: 'top'};
        }
        if (!straddling) {
            straddling = {element: blocks[index], top: rect.top, edge: 'top'};
        }
    }
    if (straddling) {
        return straddling;
    }
    // 整篇正文都在视口上方（读者已经在看评论）：正文里任何高度变化都会把评论整体推走，
    // 这时以正文底边为锚。
    const bottom = article.getBoundingClientRect().bottom;
    return bottom <= 0 ? {element: article, top: bottom, edge: 'bottom'} : null;
}

// scrollTop 只能取整数，元素位置却有小数；32 张图各丢一点会累计出好几像素，把零头留到下一次补
let scrollRemainder = 0;

function keepReadingPosition(article, mutate) {
    const anchor = article ? viewportAnchor(article) : null;
    mutate();
    if (!anchor || !anchor.element.isConnected) {
        return;
    }
    const rect = anchor.element.getBoundingClientRect();
    const shift = (anchor.edge === 'bottom' ? rect.bottom : rect.top) - anchor.top + scrollRemainder;
    const whole = Math.round(shift);
    scrollRemainder = shift - whole;
    if (whole !== 0) {
        // html/body 都声明了 scroll-behavior: smooth，直接给 scrollTop 赋值也会变成一段动画：
        // 正文先被甩走再滑回来（实测代码块折叠时甩出 4000px、滑了 1.1 秒）。补偿必须瞬时完成。
        const scroller = pageScroller();
        const previous = scroller.style.scrollBehavior;
        scroller.style.scrollBehavior = 'auto';
        scroller.scrollTop += whole;
        scroller.style.scrollBehavior = previous;
    }
}

function buildDiagram(pre, source) {
    const figure = document.createElement('figure');
    figure.className = 'article-mermaid';
    figure.setAttribute('aria-label', '文章流程图');
    figure._mermaidSource = source;
    figure._mermaidFallback = pre;

    const stage = document.createElement('div');
    stage.className = 'article-mermaid-stage';
    stage.setAttribute('role', 'button');
    stage.setAttribute('aria-label', '全屏查看文章流程图');
    stage.setAttribute('aria-disabled', 'true');
    stage.setAttribute('aria-live', 'polite');
    stage.tabIndex = 0;
    stage.textContent = '图表加载中…';
    let pointerStart = null;
    let suppressClick = false;
    stage.addEventListener('pointerdown', function (event) {
        pointerStart = {x: event.clientX, y: event.clientY};
        suppressClick = false;
    });
    stage.addEventListener('pointermove', function (event) {
        if (!pointerStart) {
            return;
        }
        if (Math.hypot(event.clientX - pointerStart.x, event.clientY - pointerStart.y) > 8) {
            suppressClick = true;
        }
    });
    stage.addEventListener('pointerup', function () {
        pointerStart = null;
    });
    stage.addEventListener('pointercancel', function () {
        pointerStart = null;
        suppressClick = false;
    });
    stage.addEventListener('click', function (event) {
        if (stage.getAttribute('aria-disabled') === 'true' || suppressClick || event.target.closest('a')) {
            suppressClick = false;
            return;
        }
        openMermaidViewer(figure, stage);
    });
    stage.addEventListener('keydown', function (event) {
        if (stage.getAttribute('aria-disabled') === 'true' || (event.key !== 'Enter' && event.key !== ' ')) {
            return;
        }
        event.preventDefault();
        openMermaidViewer(figure, stage);
    });
    figure.appendChild(stage);

    keepReadingPosition(pre.closest(ARTICLE_SELECTOR), function () {
        pre.replaceWith(figure);
    });
    return figure;
}

async function drawDiagram(figure) {
    const source = figure._mermaidSource;
    const stage = figure.querySelector('.article-mermaid-stage');
    if (!source || !stage) {
        return;
    }

    const id = 'article-mermaid-' + Date.now() + '-' + (++renderSequence);
    const article = figure.closest(ARTICLE_SELECTOR);
    keepReadingPosition(article, function () {
        figure.classList.add('is-loading');
        figure.classList.remove('is-error');
        stage.setAttribute('aria-disabled', 'true');
        stage.textContent = '图表加载中…';
    });

    try {
        const result = await mermaid.render(id, source);
        keepReadingPosition(article, function () {
            stage.innerHTML = result.svg;
            const svg = stage.querySelector('svg');
            if (svg) {
                svg.removeAttribute('height');
                svg.style.maxWidth = '100%';
                svg.setAttribute('aria-hidden', 'true');
                svg.setAttribute('focusable', 'false');
            }
            stage.setAttribute('aria-disabled', svg ? 'false' : 'true');
            if (typeof result.bindFunctions === 'function') {
                result.bindFunctions(stage);
            }
            figure.classList.remove('is-loading');
        });
    } catch (error) {
        console.error('[ArticleMermaid] render failed', error);
        keepReadingPosition(article, function () {
            figure.classList.add('is-error');
            stage.textContent = '图表加载失败，已显示原始 Mermaid 源码。';
            if (figure._mermaidFallback && !figure._mermaidFallback.isConnected) {
                figure.appendChild(figure._mermaidFallback);
            }
            figure.classList.remove('is-loading');
        });
    } finally {
        figure.classList.remove('is-loading');
    }
}

async function renderArticleMermaid(root) {
    const scope = root && root.querySelector ? root : document;
    const article = scope.matches && scope.matches(ARTICLE_SELECTOR)
        ? scope
        : scope.querySelector(ARTICLE_SELECTOR);
    if (!article) {
        return;
    }

    if (!hasMermaidWork(article)) {
        return;
    }

    // 下载 mermaid 期间源码块先显示成骨架（article-mermaid.css 的 html.mermaid-pending），下载失败就撤掉、露出源码
    themeRoot.classList.add('mermaid-pending');
    try {
        await loadMermaid();
    } catch (error) {
        themeRoot.classList.remove('mermaid-pending');
        throw error;
    }

    closeMermaidViewer();
    configureMermaid();

    const codeBlocks = Array.from(article.querySelectorAll('pre > code'));
    const diagrams = [];

    codeBlocks.forEach(function (code) {
        const pre = code.parentElement;
        if (!pre || pre.closest('.code-wrapper') || !isMermaidCandidate(code)) {
            return;
        }

        const source = (code.textContent || '').trim();
        if (!source) {
            return;
        }
        diagrams.push(buildDiagram(pre, source));
    });

    for (const diagram of diagrams) {
        await drawDiagram(diagram);
    }
}

// 明暗切换的天空动画（blog-theme-transition.js，播放期间 html 上有 blog-theme-switching）播完再重画：
// 重画一张图在手机上要占主线程两三百毫秒，和动画撞在一起，日月会一顿一顿的。动画期间图表被天空盖着，播完马上换
function themeTransitionSettled() {
    return new Promise(function (resolve) {
        const started = Date.now();
        (function check() {
            const busy = themeRoot.classList.contains('blog-theme-switching');
            if (!busy || Date.now() - started > 2000) {
                resolve();
                return;
            }
            setTimeout(check, 80);
        })();
    });
}

function rerenderForTheme() {
    const nextTheme = themeRoot.getAttribute('data-blog-theme') || 'light';
    if (nextTheme === observedTheme) {
        return;
    }
    observedTheme = nextTheme;
    closeMermaidViewer();

    renderQueue = renderQueue.then(async function () {
        await themeTransitionSettled();
        const diagrams = Array.from(document.querySelectorAll(
            ARTICLE_SELECTOR + ' .article-mermaid:not(.is-error)'
        ));
        if (!diagrams.length) {
            return;
        }

        await loadMermaid();
        configureMermaid();
        for (const diagram of diagrams) {
            await drawDiagram(diagram);
        }
    });
}

if (window.MutationObserver) {
    new MutationObserver(rerenderForTheme).observe(themeRoot, {
        attributes: true,
        attributeFilter: ['data-blog-theme']
    });
}

// 代码块美化（pinghsu-post-12）要在 Mermaid 之前先折叠普通代码块，跳过的源码块按这里的规则认，
// 不另写一套。
window.isExplicitMermaidCode = function (code) {
    return EXPLICIT_MERMAID_CLASS.test(code.className || '');
};

window.renderArticleMermaid = function (root) {
    renderQueue = renderQueue.then(function () {
        return renderArticleMermaid(root);
    });
    return renderQueue;
};
