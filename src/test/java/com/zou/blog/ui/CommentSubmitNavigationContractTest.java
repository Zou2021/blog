package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertTrue;

class CommentSubmitNavigationContractTest {

    @Test
    void articleAndGuestbookUseTheSameSubmissionLocator() throws IOException {
        for (String templateName : Arrays.asList("post.html", "links.html")) {
            String template = readResource(
                    "templates/themes/pinghsu/" + templateName);

            assertTrue(template.contains(
                    "/js/comment-submit-navigation.js"),
                    templateName);
            assertTrue(template.contains(
                    "window.CommentSubmitNavigation.locate(element);"),
                    templateName);
            assertTrue(template.contains(
                    "window.CommentSubmitNavigation.waitForComment(commentId, onFound"),
                    templateName);
        }
    }

    @Test
    void locatorAccountsForFixedHeadersAndMobileLayoutSettling()
            throws IOException {
        String script = readResource(
                "static/js/comment-submit-navigation.js");

        assertTrue(script.contains("style.position === \"fixed\""));
        assertTrue(script.contains("style.position === \"sticky\""));
        assertTrue(script.contains("header.offsetHeight"));
        assertTrue(script.contains("window.innerWidth <= 768 ? 10 : 14"));
        // 原来是 [140,380,760] 三个固定延时，在平滑滚动还没结束时就用 auto 硬校正，
        // 会把动画中途拽走。改成滚动停稳后再校正一次。
        assertTrue(script.contains("whenScrollSettles"));
        assertTrue(script.contains("SETTLE_TICK_MS"));
        assertTrue(script.contains("releaseInputFocus()"));
        assertTrue(script.contains("active.isContentEditable"));
        assertTrue(script.contains("active.blur()"));
        assertTrue(script.contains("behavior: behavior"));
        assertTrue(script.contains("targetScrollTop(element, scroller)"));
        assertTrue(script.contains("correctTargetPosition(element, smooth)"));
        assertTrue(script.contains("findScrollContainer(element)"));
        assertTrue(script.contains("scroller.getBoundingClientRect()"));
        assertTrue(script.contains("scroller.clientTop + paddingTop"));
        assertTrue(script.contains("elementRect.top - contentTop"));
        assertTrue(script.contains("prefers-reduced-motion: reduce"));
    }

    @Test
    void asynchronouslyRenderedRepliesUseMutationObserverInsteadOfBusyPolling()
            throws IOException {
        String script = readResource(
                "static/js/comment-submit-navigation.js");

        assertTrue(script.contains("new MutationObserver(resolveIfPresent)"));
        assertTrue(script.contains("observer.observe(root, {childList: true, subtree: true})"));
        assertTrue(script.contains("DEFAULT_WAIT_TIMEOUT_MS = 8000"));
        assertTrue(script.contains("observer.disconnect()"));
    }

    @Test
    void statusPollingLoadsTheSharedResumableWorkerBeforeItsPageAdapter() throws IOException {
        for (String name : Arrays.asList("post.html", "links.html")) {
            String page = readResource("templates/themes/pinghsu/" + name);
            int worker = page.indexOf("root.CommentAiPolling = factory()");
            int adapter = page.indexOf("window.CommentAiPolling.create(");
            assertTrue(worker >= 0 && adapter > worker, name);
            assertTrue(page.contains("statusPolling().restore()"), name);
            assertTrue(page.contains("timeout: 10000"), name);
        }
    }

    private String between(String content, String startMarker, String endMarker) {
        int start = content.indexOf(startMarker);
        int end = content.indexOf(endMarker, start);
        assertTrue(start >= 0, "Missing marker: " + startMarker);
        assertTrue(end > start, "Missing marker: " + endMarker);
        return content.substring(start, end);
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
