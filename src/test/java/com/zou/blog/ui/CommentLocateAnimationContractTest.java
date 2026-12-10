package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 评论定位动画的契约。
 *
 * <p>深链跳转、AI 审核后定位、回复后跳到 AI 回复、弹幕点击定位，四条路径必须
 * 共用 CommentSubmitNavigation.locate：平滑滚动 + 避让 sticky 顶栏 + 滚动停稳后
 * 再校正。历史上深链是 scrollTop 直接赋值 / behavior:'auto'，和其他几条不一致。</p>
 */
class CommentLocateAnimationContractTest {

    @Test
    void navigationModuleScrollsSmoothlyAndWaitsForTheScrollToSettle() throws IOException {
        String js = TemplateResources.read("static/js/comment-submit-navigation.js");

        assertTrue(js.contains("whenScrollSettles"), "应在滚动停稳后再校正位置");
        assertTrue(js.contains("\"smooth\""), "应使用平滑滚动");
        assertTrue(js.contains("getHeaderOffset"), "落点应避让 sticky 顶栏");
        // 目标垂直居中最显眼；元素比可用高度还高时退回顶栏下方，
        // 否则硬居中会把开头推出屏幕。
        assertTrue(js.contains("desiredViewportTop"), "落点应由统一的期望位置决定");
        assertTrue(js.contains("(available - elementHeight) / 2"), "正常情况应垂直居中");
        assertTrue(js.contains("if (elementHeight >= available)"), "超高元素应退回顶部对齐");
        assertFalse(js.contains("SETTLE_DELAYS_MS"),
                "不应再用固定延时在动画中途硬校正");
        // 浏览器可能延迟一两帧才启动平滑滚动；没观察到位移前不能判定停稳，
        // 否则又会在动画刚起步时校正，等于把 bug 换个地方复现。
        // 页面刚加载时长距离滚动 300ms 内可能还没起步，宽限期内没动过也得已经在目标上才算停稳。
        assertTrue(js.contains("moved ? stableFrames >= 3 : (elapsed >= SETTLE_GRACE_MS && atTarget)"),
                "判稳必须先观察到实际位移，或本来就停在目标上");
    }

    @Test
    void onlyTheLatestLocateMayCorrectItsLanding() throws IOException {
        String js = TemplateResources.read("static/js/comment-submit-navigation.js");
        // 深链曾先滚到父评论、再滚到楼中楼回复：父评论那次的停稳校正在两段滚动都停下后
        // 才触发，把页面从回复拉回父评论（2026-09-24 手机端实测往回拉了 415px）。
        assertTrue(js.contains("var generation = ++locateGeneration;"), "每次定位都应有自己的序号");
        assertTrue(js.contains("generation !== locateGeneration"), "旧的定位不应在新定位之后再校正");
        assertTrue(js.contains("lastUserIntentAt > startedAt"), "用户自己动手滚动后不应再校正");
    }

    @Test
    void articleDeepLinkToAReplyLocatesOnlyOnce() throws IOException {
        String html = TemplateResources.read("templates/themes/pinghsu/post.html");
        assertTrue(html.contains("/js/comment-deep-link.js"), "文章页应载入共用的深链处理器");
        String js = TemplateResources.read("static/js/comment-deep-link.js");
        int expand = js.indexOf("window.openCommentReplies(threadId, expandLink).then(");
        int locate = js.indexOf("if (reply && container.contains(reply)) locateElement(reply);", expand);
        int fallback = js.indexOf("else locateParent(", locate);
        assertTrue(expand >= 0 && locate > expand && fallback > locate,
                "应等待回复列表，再直接定位回复；目标缺失时才回退到父评论");
    }

    @Test
    void reducedMotionUsersStillGetAnInstantJump() throws IOException {
        String js = TemplateResources.read("static/js/comment-submit-navigation.js");
        assertTrue(js.contains("prefersReducedMotion"), "应尊重 prefers-reduced-motion");
    }

    @Test
    void guestbookDeepLinkDelegatesToTheSharedLocate() throws IOException {
        String html = TemplateResources.read("templates/themes/pinghsu/links.html");
        assertTrue(html.contains("window.CommentSubmitNavigation.locate(element)"),
                "留言页深链应复用共用定位");
    }

    @Test
    void driftRecheckKnowsTheStickyHeaderHeight() throws IOException {
        String html = TemplateResources.read("templates/themes/pinghsu/links.html");
        // 只判 top < 0 会漏掉"目标被 sticky 顶栏压住"这一档：桌面端实测顶栏 78px、
        // 目标停在 72px，看上去在视口内，其实上缘已经被挡住。
        assertTrue(html.contains("rect.top < headerBottom - 4"),
                "漂移复查必须算上 sticky 顶栏高度");
        // 判据要跟着落点走：居中之后 rect.top 本就在视口中部，
        // 写死的"超过 60% 视口高即漂移"会把正常落点误判。
        assertTrue(html.contains("nav.desiredViewportTop(element)"),
                "漂移判据应以期望落点为基准");
        assertTrue(html.contains("var nav = window.CommentSubmitNavigation")
                        && html.contains("nav.getHeaderOffset()"),
                "顶栏高度应取自共用定位模块，避免两套算法");
    }

    @Test
    void driftWatchOutlivesSlowImagesButYieldsToTheUser() throws IOException {
        String html = TemplateResources.read("templates/themes/pinghsu/links.html");
        // 弱网下图片加载完之前布局一直在长，2.5s 的复查窗口不够用；
        // 但窗口一旦拉长，就必须在用户自己滚动时立刻停手，不能跟用户抢滚动条。
        assertTrue(html.contains("checkCount > 16"), "漂移复查窗口应覆盖慢速图片加载");
        assertTrue(html.contains("userTookOver"), "用户开始滚动后应立即让位");
        assertTrue(html.contains("'wheel', 'touchstart', 'keydown'"),
                "滚轮、触摸与键盘都算用户接管");
    }

    @Test
    void articleDeepLinkDelegatesToTheSharedLocate() throws IOException {
        String html = TemplateResources.read("templates/themes/pinghsu/post.html");
        assertTrue(html.contains("window.CommentSubmitNavigation.locate(element)"),
                "文章页深链应复用共用定位");
        assertFalse(html.contains("element.scrollIntoView({behavior: 'auto', block: 'center'})"),
                "文章页深链不应再硬跳");
    }

    @Test
    void auditAndReplyFlowsShareTheSameLocate() throws IOException {
        String js = TemplateResources.read("static/js/comment-audit-core.js");
        assertTrue(js.contains("window.CommentSubmitNavigation.locate(element)"),
                "AI 审核与回复后定位应复用共用定位");
        assertTrue(js.contains("waitForCommentElement(targetCommentId, scrollToCommentElement)"),
                "回复后应等目标出现再定位");
    }
}
