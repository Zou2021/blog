/* eslint-disable no-console */
"use strict";

// All comment/status/fragment endpoints are intercepted below. The matrix
// exercises the production-rendered page without creating test data or mail.

const path = require("path");

const playwrightRoot = process.env.PLAYWRIGHT_CORE_PATH
    || path.join(process.env.TEMP || "", "codex-blog-browser", "node_modules", "playwright-core");
const { chromium } = require(playwrightRoot);

const baseUrl = (process.env.BLOG_BASE_URL || "http://localhost:8091").replace(/\/$/, "");
const edgePath = process.env.EDGE_PATH
    || "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe";
const navigationScript = path.resolve(__dirname,
    "../../main/resources/static/js/comment-submit-navigation.js");
const expectedNavigationVersion = process.env.NAVIGATION_VERSION || "20260831a";
const injectLocalNavigation = process.env.INJECT_LOCAL_NAV === "1";

const devices = [
    {name: "pc", viewport: {width: 1440, height: 900}, mobile: false},
    {name: "mobile", viewport: {width: 390, height: 844}, mobile: true}
];

const scenarios = [
    {name: "blogger-comment", page: "post", reply: false, ai: false},
    {name: "reader-comment-ai-reply", page: "post", reply: false, ai: true},
    {name: "blogger-reply", page: "post", reply: true, ai: false},
    {name: "reader-reply-ai-reply", page: "post", reply: true, ai: true},
    {name: "blogger-message", page: "about", reply: false, ai: false},
    {name: "reader-message-ai-reply", page: "about", reply: false, ai: true},
    {name: "blogger-message-reply", page: "about", reply: true, ai: false},
    {name: "reader-message-reply-ai-reply", page: "about", reply: true, ai: true}
];

function rootFragment(threadId, replyCount, targetId) {
    const target = targetId === threadId
        ? `id="comment-${targetId}" data-e2e-target="true"`
        : `id="comment-${threadId}"`;
    const replies = replyCount > 0
        ? `<a class="show-replies" data-commentid="${threadId}" data-replycount="${replyCount}"><button>展开${replyCount}条回复</button></a>`
        : "";
    return `<div class="ui threaded comments" style="max-width:100%">
        <div class="comment" ${target} style="min-height:120px">
          <a class="avatar"><img src="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw=="></a>
          <div class="content"><a class="author"><span>滚动测试</span></a>
            <div class="text"><p class="comment-content">滚动定位测试内容</p></div>
            <div class="actions">${replies}</div>
            <div class="replies-container" id="replies-${threadId}"></div>
          </div>
        </div>
      </div>`;
}

function replyRecord(id, parentId, children) {
    return {
        id,
        nickname: id % 2 ? "测试读者" : "AI小助手",
        parentName: "定位父评论",
        content: "滚动定位测试回复",
        avatar: "data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==",
        province: "测试属地",
        createTime: new Date().toISOString(),
        parentId,
        replyComments: children || []
    };
}

async function discoverArticlePath(request) {
    const response = await request.get(`${baseUrl}/`);
    const html = await response.text();
    const match = html.match(/href="(\/post\/[^"]+)"/);
    if (!match) throw new Error("No published article was found on the home page");
    return match[1];
}

async function installMockWorkflow(page, scenario, ids) {
    const statusProbe = {
        enabled: !injectLocalNavigation && scenario.name === "reader-comment-ai-reply",
        requestCount: 0,
        activeRequests: 0,
        maxConcurrentRequests: 0
    };

    await page.route("**/*", async route => {
        const request = route.request();
        const url = new URL(request.url());
        const pathname = url.pathname;

        if (request.method() === "POST" && pathname === "/comments") {
            return route.fulfill({
                status: 200,
                contentType: "application/json",
                body: JSON.stringify({success: true, commentId: ids.submitted})
            });
        }

        if (request.method() === "GET" && pathname === `/api/comments/detail/${ids.submitted}`) {
            const requestNumber = ++statusProbe.requestCount;
            statusProbe.activeRequests++;
            statusProbe.maxConcurrentRequests = Math.max(
                statusProbe.maxConcurrentRequests, statusProbe.activeRequests);
            if (statusProbe.enabled && requestNumber === 1) {
                await new Promise(resolve => setTimeout(resolve, 2400));
            }
            const stagedStatus = statusProbe.enabled
                ? Math.min(requestNumber, 3)
                : (scenario.ai ? 3 : 1);
            const detail = {
                id: ids.submitted,
                blogId: ids.blogId,
                threadId: ids.thread,
                parentId: scenario.reply ? ids.thread : -1,
                status: stagedStatus,
                statusText: stagedStatus === 3 ? "已回复"
                    : (stagedStatus === 2 ? "AI回复中" : "已通过"),
                needAiReply: statusProbe.enabled && stagedStatus < 3
            };
            if (scenario.ai && stagedStatus === 3) detail.aiReply = {id: ids.ai};
            try {
                await route.fulfill({
                    status: 200,
                    contentType: "application/json",
                    body: JSON.stringify(detail)
                });
            } finally {
                statusProbe.activeRequests--;
            }
            return;
        }

        if (request.method() === "GET"
            && (pathname === "/comments/fragment" || pathname === "/comments/about/fragment")) {
            const target = scenario.ai ? ids.ai : ids.submitted;
            const count = scenario.reply || scenario.ai ? (scenario.ai ? 2 : 1) : 0;
            return route.fulfill({
                status: 200,
                contentType: "text/html; charset=utf-8",
                body: rootFragment(ids.thread, count, target)
            });
        }

        if (request.method() === "GET" && pathname === "/comments/replies/tree") {
            let records;
            if (scenario.reply && scenario.ai) {
                records = [replyRecord(ids.submitted, ids.thread,
                    [replyRecord(ids.ai, ids.submitted)])];
            } else if (scenario.reply) {
                records = [replyRecord(ids.submitted, ids.thread)];
            } else {
                records = [replyRecord(ids.ai, ids.thread)];
            }
            return route.fulfill({
                status: 200,
                contentType: "application/json",
                body: JSON.stringify(records)
            });
        }

        return route.continue();
    });
    return statusProbe;
}

async function preparePageNavigation(page) {
    if (injectLocalNavigation) {
        await page.addScriptTag({path: navigationScript});
        await page.evaluate(() => {
            window.scrollToCommentElement = function (element) {
                return window.CommentSubmitNavigation.locate(element);
            };
            window.waitForCommentElement = function (commentId, callback) {
                return window.CommentSubmitNavigation.waitForComment(commentId, callback, {
                    onTimeout: function () {
                        throw new Error("comment locate timeout");
                    }
                });
            };
        });
        return {source: "injected-local", version: "local-file"};
    }

    await page.waitForFunction(() => window.CommentSubmitNavigation
        && typeof window.CommentSubmitNavigation.locate === "function"
        && typeof window.CommentSubmitNavigation.waitForComment === "function", null, {
        timeout: 12000
    });

    const contract = await page.evaluate(() => {
        const script = Array.from(document.scripts).find(candidate => {
            if (!candidate.src) return false;
            try {
                return new URL(candidate.src, window.location.href).pathname
                    .endsWith("/js/comment-submit-navigation.js");
            } catch (ignored) {
                return false;
            }
        });
        const scriptUrl = script ? new URL(script.src, window.location.href) : null;
        const scrollSource = typeof window.scrollToCommentElement === "function"
            ? Function.prototype.toString.call(window.scrollToCommentElement) : "";
        const waitSource = typeof window.waitForCommentElement === "function"
            ? Function.prototype.toString.call(window.waitForCommentElement) : "";
        return {
            src: scriptUrl ? scriptUrl.href : "",
            version: scriptUrl ? scriptUrl.searchParams.get("v") : null,
            delegatesLocate: scrollSource.includes("CommentSubmitNavigation"),
            delegatesWait: waitSource.includes("CommentSubmitNavigation")
        };
    });

    if (!contract.src
        || contract.version !== expectedNavigationVersion
        || !contract.delegatesLocate
        || !contract.delegatesWait) {
        throw new Error(`page navigation contract mismatch: ${JSON.stringify(contract)}`);
    }
    return {source: "page", version: contract.version, src: contract.src};
}

async function armDelayedLayoutShift(page, targetId) {
    await page.evaluate(id => {
        const state = {
            targetId: String(id),
            installed: false,
            firstShiftDone: false,
            secondShiftDone: false
        };
        window.__commentE2ELayoutShift = state;

        const root = document.getElementById("comment-container") || document.body;
        const install = function () {
            const target = document.getElementById(`comment-${id}`);
            if (!target || state.installed || !target.parentNode) return false;

            state.installed = true;
            observer.disconnect();
            const spacer = document.createElement("div");
            spacer.setAttribute("data-e2e-delayed-spacer", String(id));
            spacer.style.cssText = "height:0;min-height:0;margin:0;padding:0;border:0;pointer-events:none;";
            target.parentNode.insertBefore(spacer, target);

            window.setTimeout(function () {
                spacer.style.height = "96px";
                state.firstShiftDone = true;
            }, 220);
            window.setTimeout(function () {
                spacer.style.height = "180px";
                state.secondShiftDone = true;
            }, 560);
            return true;
        };

        const observer = new MutationObserver(install);
        observer.observe(root, {childList: true, subtree: true});
        install();
    }, targetId);
}

async function fillMainComment(page, scenario) {
    await page.locator("#comment-form").scrollIntoViewIfNeeded();
    await page.evaluate(({name, qq}) => {
        const textarea = document.getElementById("aaa");
        const editable = document.getElementById("comment-editable");
        const nickname = document.getElementById("nickname");
        const qqInput = document.getElementById("QQ");
        textarea.value = `e2e-${name}`;
        editable.textContent = textarea.value;
        nickname.value = name;
        qqInput.value = qq;
        const email = document.querySelector("input[name='email']");
        if (email) email.value = `${qq}@qq.com`;
    }, {name: scenario.name, qq: scenario.ai ? "100001" : "100000001"});
    await page.locator("#comment-btn").click();
}

async function fillReply(page, scenario) {
    const reply = page.locator("#comment-container .comment .reply").first();
    await reply.scrollIntoViewIfNeeded();
    await reply.click();
    await page.locator("#reply-modal").waitFor({state: "visible"});
    await page.evaluate(({name, qq}) => {
        const modal = document.getElementById("reply-modal");
        modal.querySelector("#reply-textarea").value = `e2e-${name}`;
        modal.querySelector("#reply-editable").textContent = `e2e-${name}`;
        modal.querySelector(".reply-nickname").value = name;
        modal.querySelector(".reply-qq").value = qq;
    }, {name: scenario.name, qq: scenario.ai ? "100001" : "100000001"});
    await page.locator("#reply-modal .submit-btn").click();
}

async function assertLocated(page, targetId) {
    const target = page.locator(`#comment-${targetId}`);
    await target.waitFor({state: "visible", timeout: 12000});
    await page.waitForFunction(id => {
        const node = document.getElementById(`comment-${id}`);
        return node && node.classList.contains("comment-locate-marker-active");
    }, targetId, {timeout: 12000});
    await page.waitForFunction(id => window.__commentE2ELayoutShift
        && window.__commentE2ELayoutShift.targetId === String(id)
        && window.__commentE2ELayoutShift.secondShiftDone, targetId, {timeout: 12000});
    await page.waitForTimeout(360);

    const readMetrics = id => page.evaluate(commentId => {
        const targetElement = document.getElementById(`comment-${commentId}`);
        const rect = targetElement.getBoundingClientRect();
        const headerOffset = window.CommentSubmitNavigation
            ? window.CommentSubmitNavigation.getHeaderOffset() : 0;
        const scrollingElement = document.scrollingElement || document.documentElement;
        const maxScrollY = Math.max(0, scrollingElement.scrollHeight - window.innerHeight);
        const visibleTop = Math.max(rect.top, headerOffset, 0);
        const visibleBottom = Math.min(rect.bottom, window.innerHeight);
        const visibleLeft = Math.max(rect.left, 0);
        const visibleRight = Math.min(rect.right, window.innerWidth);
        const sampleY = visibleTop + Math.max(1, Math.min(20,
            (visibleBottom - visibleTop) / 2));
        const sampleXs = [0.2, 0.5, 0.8].map(ratio =>
            visibleLeft + (visibleRight - visibleLeft) * ratio);
        const hits = sampleXs.map(x => document.elementFromPoint(x, sampleY));
        const unobscured = hits.some(hit => hit
            && (hit === targetElement || targetElement.contains(hit)));
        const blockingHit = hits.find(hit => hit
            && hit !== targetElement && !targetElement.contains(hit));
        return {
            id: targetElement.id,
            top: rect.top,
            bottom: rect.bottom,
            left: rect.left,
            right: rect.right,
            viewportHeight: window.innerHeight,
            viewportWidth: window.innerWidth,
            headerOffset,
            pageY: window.pageYOffset,
            maxScrollY,
            atPageBottom: maxScrollY - window.pageYOffset <= 4,
            pulse: targetElement.classList.contains("comment-locate-marker-active"),
            activeIds: Array.from(document.querySelectorAll(".comment-locate-marker-active"))
                .map(node => node.id),
            visibleHeight: Math.max(0, visibleBottom - visibleTop),
            visibleWidth: Math.max(0, visibleRight - visibleLeft),
            unobscured,
            blockingHit: blockingHit ? {
                tag: blockingHit.tagName,
                id: blockingHit.id,
                className: String(blockingHit.className || "")
            } : null
        };
    }, id);

    const first = await readMetrics(targetId);
    await page.waitForTimeout(360);
    const result = await readMetrics(targetId);
    const expectedId = `comment-${targetId}`;
    const topAligned = result.atPageBottom
        ? result.top >= result.headerOffset - 5
        : Math.abs(result.top - result.headerOffset) <= 8;
    const stable = Math.abs(result.top - first.top) <= 3
        && Math.abs(result.pageY - first.pageY) <= 3;

    if (result.id !== expectedId
        || !result.pulse
        || result.activeIds.length !== 1
        || result.activeIds[0] !== expectedId
        || !topAligned
        || result.visibleHeight < 24
        || result.visibleWidth < Math.min(48, result.viewportWidth / 3)
        || !result.unobscured
        || !stable) {
        throw new Error(`exact target not stably visible: ${JSON.stringify({first, result})}`);
    }
    return result;
}

async function runNestedScrollFixture(browser, device) {
    const context = await browser.newContext({
        viewport: device.viewport,
        isMobile: device.mobile,
        hasTouch: device.mobile
    });
    const page = await context.newPage();
    try {
        await page.setContent(`<!doctype html>
          <html><head><style>
            html,body{margin:0;width:100%;height:100%;overflow:hidden}
            #header{position:fixed;z-index:2;top:0;left:0;right:0;height:64px;background:#fff}
            #keyboard-input{position:fixed;top:86px;left:24px;width:120px}
            #keyboard-editable{position:fixed;top:118px;left:24px;width:120px;height:24px}
            #nested-scroller{position:absolute;top:180px;left:24px;width:calc(100% - 48px);
              height:260px;overflow-y:auto;border:2px solid #444;padding-top:18px;box-sizing:border-box}
            .before{height:820px}.after{height:520px}
            #comment-nested-target{height:72px;background:#7dd3fc;box-sizing:border-box}
          </style></head><body>
            <header id="header"></header>
            <input id="keyboard-input" value="mobile keyboard">
            <div id="keyboard-editable" contenteditable="true">editable keyboard</div>
            <div id="nested-scroller">
              <div class="before"></div>
              <div class="comment" id="comment-nested-target">nested target</div>
              <div class="after"></div>
            </div>
          </body></html>`);
        await page.addScriptTag({path: navigationScript});
        const focusContract = await page.evaluate(() => {
            const input = document.getElementById("keyboard-input");
            const editable = document.getElementById("keyboard-editable");
            const target = document.getElementById("comment-nested-target");

            input.focus();
            const inputFocusedBefore = document.activeElement === input;
            window.CommentSubmitNavigation.locate(
                target, {behavior: "auto"}
            );
            const inputBlurredAfter = document.activeElement !== input;

            editable.focus();
            const editableFocusedBefore = document.activeElement === editable;
            window.CommentSubmitNavigation.locate(target, {behavior: "auto"});
            const editableBlurredAfter = document.activeElement !== editable;

            return {
                inputFocusedBefore,
                inputBlurredAfter,
                editableFocusedBefore,
                editableBlurredAfter
            };
        });
        await page.waitForTimeout(900);
        const metrics = await page.evaluate(() => {
            const scroller = document.getElementById("nested-scroller");
            const target = document.getElementById("comment-nested-target");
            const scrollerRect = scroller.getBoundingClientRect();
            const targetRect = target.getBoundingClientRect();
            const paddingTop = parseFloat(getComputedStyle(scroller).paddingTop) || 0;
            const expectedTop = scrollerRect.top + scroller.clientTop + paddingTop;
            const hit = document.elementFromPoint(
                targetRect.left + Math.min(30, targetRect.width / 2),
                Math.max(expectedTop + 4, targetRect.top + 4)
            );
            return {
                expectedTop,
                targetTop: targetRect.top,
                targetBottom: targetRect.bottom,
                scrollerTop: scrollerRect.top,
                scrollerBottom: scrollerRect.bottom,
                paddingTop,
                documentScrollY: window.pageYOffset,
                nestedScrollTop: scroller.scrollTop,
                unobscured: !!hit && (hit === target || target.contains(hit))
            };
        });
        if (Math.abs(metrics.targetTop - metrics.expectedTop) > 5
            || metrics.targetBottom > metrics.scrollerBottom + 1
            || metrics.documentScrollY !== 0
            || !metrics.unobscured
            || !focusContract.inputFocusedBefore
            || !focusContract.inputBlurredAfter
            || !focusContract.editableFocusedBefore
            || !focusContract.editableBlurredAfter) {
            throw new Error(`nested scroll/focus contract failed: ${JSON.stringify({
                metrics, focusContract
            })}`);
        }
        console.log(`PASS ${device.name} nested-scroll-fixture top=${metrics.targetTop.toFixed(1)}`);
        return metrics;
    } finally {
        await context.close();
    }
}

(async () => {
    const browser = await chromium.launch({
        executablePath: edgePath,
        headless: true,
        args: ["--disable-gpu", "--no-first-run"]
    });
    const results = [];
    let sequence = 920000;
    try {
        for (const device of devices) {
            await runNestedScrollFixture(browser, device);
        }

        const discovery = await browser.newContext();
        const articlePath = await discoverArticlePath(discovery.request);
        await discovery.close();

        for (const device of devices) {
            for (const scenario of scenarios) {
                sequence += 10;
                const context = await browser.newContext({
                    viewport: device.viewport,
                    isMobile: device.mobile,
                    hasTouch: device.mobile,
                    userAgent: device.mobile
                        ? "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 Chrome/138 Mobile Safari/537.36"
                        : undefined
                });
                const page = await context.newPage();
                const ids = {
                    submitted: sequence,
                    ai: sequence + 1,
                    thread: sequence + 2,
                    blogId: scenario.page === "about" ? 1 : 2
                };
                if (!scenario.reply) ids.thread = ids.submitted;
                const statusProbe = await installMockWorkflow(page, scenario, ids);
                const url = scenario.page === "about"
                    ? `${baseUrl}/about`
                    : `${baseUrl}${articlePath}`;
                await page.goto(url, {waitUntil: "domcontentloaded", timeout: 45000});
                await page.locator("#comment-btn").waitFor({state: "visible", timeout: 30000});
                const navigation = await preparePageNavigation(page);
                const target = scenario.ai ? ids.ai : ids.submitted;
                await armDelayedLayoutShift(page, target);

                if (scenario.reply) {
                    const threadId = await page.locator("#comment-container .comment").first()
                        .getAttribute("id");
                    const match = threadId && threadId.match(/comment-(\d+)/);
                    if (!match) throw new Error("Cannot find a root comment for reply testing");
                    ids.thread = Number(match[1]);
                    await fillReply(page, scenario);
                } else {
                    await fillMainComment(page, scenario);
                }

                const metrics = await assertLocated(page, target);
                if (statusProbe.enabled && (statusProbe.requestCount < 3
                    || statusProbe.maxConcurrentRequests !== 1
                    || statusProbe.activeRequests !== 0)) {
                    throw new Error(`status polling was not serial: ${JSON.stringify(statusProbe)}`);
                }
                results.push({device: device.name, scenario: scenario.name,
                    target, navigation, metrics});
                console.log(`PASS ${device.name} ${scenario.name} target=${target} `
                    + `top=${metrics.top.toFixed(1)} source=${navigation.source}`);
                await context.close();
            }
        }
    } finally {
        await browser.close();
    }
    console.log(`SUMMARY ${results.length}/${devices.length * scenarios.length} passed`);
})().catch(error => {
    console.error(error && error.stack ? error.stack : error);
    process.exitCode = 1;
});
