package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommentPickerInteractionContractTest {

    @Test
    void stickerPanelStaysInsideTheDesktopViewport() throws IOException {
        String script = readResource("static/js/comment-sticker-picker.js");
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(script.contains("function placePanel(state)"));
        // 优先向下展开，下方不到 300px 且上方更宽裕才翻上去
        assertTrue(script.contains("availableBelow < MIN_COMFORT_HEIGHT"));
        assertTrue(script.contains("availableAbove > availableBelow"));
        assertTrue(script.contains("viewportHeight - height - gutter"));
        assertTrue(script.contains("viewportWidth - width - gutter"));
        assertTrue(script.contains("window.addEventListener('resize'"));
        assertTrue(script.contains("document.addEventListener('scroll'"));
        assertTrue(stylesheet.contains(".comment-sticker-panel-upward"));
        assertTrue(stylesheet.contains("min-height: 0;"));
    }

    @Test
    void successfulSubmissionClearsVisibleAndSerializedCommentEditors()
            throws IOException {
        String template = readResource(
                "templates/themes/pinghsu/post.html");

        assertTrue(template.contains("function clearMainCommentEditor()"));
        assertTrue(template.contains("editable.innerHTML = '';"));
        assertTrue(template.contains(
                "editable.dispatchEvent(new Event('input', { bubbles: true }));"));
        assertTrue(template.contains("textarea.value = '';"));
        assertTrue(template.contains("clearMainCommentEditor();"));
    }

    @Test
    void pickerPanelIsPortaledAboveTheReplyModalOnlyWhileOpen()
            throws IOException {
        String script = readResource("static/js/comment-sticker-picker.js");
        String stylesheet = readResource("static/css/airjournal.css");

        String open = functionBody(script, "function openPicker(state) {");
        assertTrue(open.contains("document.body.appendChild(state.backdrop);"));
        assertTrue(open.contains("document.body.appendChild(state.panel);"));
        String close = functionBody(script, "function closePicker(state, restoreFocus) {");
        assertTrue(close.contains("element.parentNode.removeChild(element);"));
        // 回复弹窗 z-index 是 9999，面板与遮罩要压在它上面
        assertTrue(blockStartingAt(stylesheet, ".comment-sticker-panel {").contains("z-index: 10030;"));
        assertTrue(blockStartingAt(stylesheet, ".comment-sticker-backdrop {").contains("z-index: 10029;"));
    }

    @Test
    void mobileKeyboardResizeDoesNotDetachTheFocusedSearchInput()
            throws IOException {
        String script = readResource("static/js/comment-sticker-picker.js");

        assertTrue(script.contains(
                "state.backdrop.parentNode !== document.body"));
        assertTrue(script.contains(
                "state.panel.parentNode !== document.body"));
        // 视口变化只重新计算位置，绝不重新挂载节点
        assertFalse(functionBody(script, "function applyViewportMode(state) {")
                .contains("appendChild"));
        assertFalse(functionBody(script, "function placePanel(state) {")
                .contains("appendChild"));
        assertTrue(script.contains("window.visualViewport.addEventListener('resize'"));
        assertTrue(script.contains("viewportHeight - viewport.height - viewport.offsetTop"));
        assertTrue(script.contains("state.pageLockToken = stability.acquire"));
        assertTrue(script.contains("stability.release(state.pageLockToken)"));
        assertTrue(script.contains("focusWithoutPageScroll("));
        assertFalse(script.contains("state.trigger.focus();"));
        assertFalse(script.contains("state.editor.focus();"));
    }

    @Test
    void stickerPickingHonoursTheImageLimitAndRemembersRecentStickers()
            throws IOException {
        String script = readResource("static/js/comment-sticker-picker.js");

        // 与照片上传、AI 审核共用 4 张的上限
        assertTrue(script.contains("var MAX_IMAGES = 4;"));
        assertTrue(script.contains("state.photoState.items.length"));
        String pick = functionBody(script, "function pickSticker(state, itemButton) {");
        assertTrue(pick.contains("if (updateLimit(state)) {"));
        assertTrue(pick.contains("rememberRecent(item);"));
        // 手机抽屉盖住输入框，选完就收；电脑浮层不挡，可以连着选
        assertTrue(pick.contains("if (state.mobile) {\n            closePicker(state, false);"));
        // localStorage 在隐私模式下会抛错，读写都要兜住
        assertTrue(functionBody(script, "function readRecent() {").contains("catch (ignored)"));
        assertTrue(functionBody(script, "function rememberRecent(item) {").contains("catch (ignored)"));
        // 滚到底自动加载下一页，第一页不满一屏时主动补
        assertTrue(script.contains("function nearListEnd(state)"));
        assertTrue(script.contains("state.body.addEventListener('scroll'"));
    }

    @Test
    void closingReplyPickerRestoresScrollBeforeItsFocusedNodesAreRemoved()
            throws IOException {
        String script = readResource("static/js/comment-sticker-picker.js");
        String stability = readResource("static/js/page-scroll-stability.js");
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(script.contains("closePicker(state, false);"));
        assertTrue(script.indexOf("closePicker(state, false);")
                < script.indexOf("state.destroyed = true;"));
        assertTrue(script.contains("state.openPagePosition = capturePagePosition();"));
        assertTrue(stability.contains("body.style.position = 'fixed';"));
        assertTrue(stability.contains("body.style.top = (-position.y) + 'px';"));
        assertTrue(stability.contains("body.style.position = snapshot.bodyPosition;"));
        assertTrue(stability.contains("element.focus({preventScroll: true});"));
        assertTrue(stability.contains("window.requestAnimationFrame(function ()"));
        assertTrue(stability.contains("Object.keys(activeLocks).length"));

        String mobileBodyBlock = blockStartingAt(
                stylesheet,
                "body.comment-sticker-open {");
        assertFalse(mobileBodyBlock.contains("overflow: hidden"));
        assertTrue(stylesheet.contains(".comment-sticker-backdrop"));
        assertTrue(stylesheet.contains("touch-action: none;"));
        assertTrue(stylesheet.contains("overscroll-behavior: contain;"));
    }

    @Test
    void replyAndArticleAssistantUseTheSharedScrollStabilityLifecycle()
            throws IOException {
        String template = readResource("templates/themes/pinghsu/post.html");
        String header = readResource("templates/themes/pinghsu/header.html");

        assertTrue(header.contains(
                "/js/page-scroll-stability.js"));
        assertTrue(template.contains("const modalToClose = replyModal;"));
        assertTrue(template.contains("stickerPickerToDestroy.destroy();"));
        assertTrue(template.contains(
                "window.PageScrollStability.acquire('reply-modal')"));
        assertTrue(template.contains(
                "window.PageScrollStability.release(\n                    scrollLockToRelease)"));
        assertTrue(template.contains(
                "window.PageScrollStability.acquire(\n                    'article-ai-chat')"));
        assertTrue(template.contains(
                "window.PageScrollStability.release(\n                    chatPageScrollLock)"));
        assertTrue(template.contains(
                "if (!isOpen || !chatWindow.classList.contains('active'))"));

        String mobileChatBodyBlock = blockStartingAt(
                template,
                "body.ai-chat-open {");
        assertFalse(mobileChatBodyBlock.contains("overflow: hidden"));
        assertTrue(mobileChatBodyBlock.contains("overscroll-behavior: none"));
    }

    @Test
    void otherPcAndMobileOverlaysDoNotMutateBodyOverflowDirectly()
            throws IOException {
        String header = readResource("templates/themes/pinghsu/header.html");
        String proverbs = readResource("templates/themes/pinghsu/proverbs.html");
        String admin = readResource("templates/admin/module/macros.html") + readResource("static/js/admin-core.js");

        assertTrue(header.contains(
                "window.PageScrollStability.acquire(\n                        'spotlight-search')"));
        assertTrue(header.contains(
                "window.PageScrollStability.release(\n                        searchScrollLock)"));
        assertFalse(header.contains("document.body.style.overflow = 'hidden'"));
        assertFalse(header.contains("document.body.style.overflow = ''"));

        assertTrue(proverbs.contains(
                "/js/page-scroll-stability.js?v=20260820a"));
        assertTrue(proverbs.contains(
                "window.PageScrollStability.acquire(\n                        'proverb-editor')"));
        assertTrue(proverbs.contains(
                "window.PageScrollStability.release(\n                        AppState.modalScrollLock)"));
        assertFalse(proverbs.contains("document.body.style.overflow = 'hidden'"));
        assertFalse(proverbs.contains("document.body.style.overflow = ''"));

        assertTrue(admin.contains(
                "/js/page-scroll-stability.js"));
        assertTrue(admin.contains(
                "window.PageScrollStability.acquire("));
        assertTrue(admin.contains(
                "window.PageScrollStability.release(sidebarScrollLock)"));
        assertTrue(admin.contains("'admin-sidebar'"));
        assertTrue(admin.contains("focusSidebarControl("));
    }

    @Test
    void commentToolTriggersDoNotPaintHoverOrPressedBackgrounds() throws IOException {
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(stylesheet.contains(".emoji-container > .emoji-trigger,"));
        assertTrue(stylesheet.contains(".reply-modal .emoji-trigger"));
        assertTrue(stylesheet.contains(".comment-sticker-trigger {"));
        assertTrue(stylesheet.contains("background: transparent !important;"));
        assertTrue(stylesheet.contains("background-image: none !important;"));
        assertTrue(stylesheet.contains("transform: none !important;"));
        assertTrue(stylesheet.contains(".comment-sticker-trigger:focus-visible"));
        assertFalse(readResource("static/js/comment-main-editor.js").contains("#f0f7ff"));
        assertFalse(readResource("static/js/comment-core.js").contains("#f0f7ff"));
    }

    @Test
    void articleGuestbookAndReplyScriptsDoNotRestoreLegacyClickPaint() throws IOException {
        String header = readResource("templates/themes/pinghsu/header.html");
        assertTrue(header.contains(
                "/js/page-scroll-stability.js"));
        for (String templateName : Arrays.asList("post.html", "links.html")) {
            String template = readResource(
                    "templates/themes/pinghsu/" + templateName);

            assertTrue(template.contains(
                    "/js/comment-sticker-picker.js"),
                    templateName);
            assertFalse(template.contains("'background': '#e9f2ff'"),
                    templateName);
            assertFalse(template.contains(
                    "this.style.background = '#e9f2ff'"),
                    templateName);
            assertFalse(template.contains(
                    "this.style.boxShadow = '0 0 0 2px rgba(37, 117, 252, 0.25)'"),
                    templateName);
        }
    }

    private String blockStartingAt(String source, String marker)
            throws IOException {
        int start = source.indexOf(marker);
        if (start < 0) {
            throw new IOException("Missing block marker: " + marker);
        }
        int end = source.indexOf('}', start);
        if (end < 0) {
            throw new IOException("Unterminated block marker: " + marker);
        }
        return source.substring(start, end + 1);
    }

    /** 从 marker 起按花括号配对截到函数结束（JS 函数体里有嵌套块，不能停在第一个 }）。 */
    private String functionBody(String source, String marker) throws IOException {
        int start = source.indexOf(marker);
        if (start < 0) {
            throw new IOException("Missing function marker: " + marker);
        }
        int depth = 0;
        for (int index = source.indexOf('{', start); index < source.length(); index++) {
            char current = source.charAt(index);
            if (current == '{') {
                depth++;
            } else if (current == '}' && --depth == 0) {
                return source.substring(start, index + 1);
            }
        }
        throw new IOException("Unterminated function marker: " + marker);
    }

    private String readResource(String path) throws IOException {
        if (path.startsWith("templates/")) return TemplateResources.read(path);
        InputStream input = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream(path);
        if (input == null) {
            throw new IOException("Missing test resource: " + path);
        }

        try (InputStream stream = input;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8)
                    .replace("\r\n", "\n")
                    .replace('\r', '\n');
        }
    }
}
