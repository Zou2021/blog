package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArticleMermaidViewerContractTest {

    @Test
    void viewerKeepsMermaidAsNativeSvg() throws IOException {
        String script = readResource("static/js/article-mermaid.js");

        assertTrue(script.contains("const clonedSvg = sourceSvg.cloneNode(true)"));
        assertTrue(script.contains("makeClonedSvgIdsUnique(clonedSvg)"));
        assertTrue(script.contains("svg.querySelectorAll('style')"));
        assertTrue(script.contains("viewerState.canvas.replaceChildren(clonedSvg)"));
        assertFalse(script.contains("toDataURL("), "Mermaid 全屏查看不能退化为位图");
    }

    @Test
    void viewerSupportsDesktopMobileAndKeyboardInteraction() throws IOException {
        String script = readResource("static/js/article-mermaid.js");

        assertTrue(script.contains("addEventListener('wheel'"));
        assertTrue(script.contains("addEventListener('pointerdown'"));
        assertTrue(script.contains("addEventListener('pointermove'"));
        assertTrue(script.contains("viewerState.pointers.size === 2"));
        assertTrue(script.contains("const VIEWER_DOUBLE_TAP_MS = 320"));
        assertTrue(script.contains("function registerViewerTap(event)"));
        assertTrue(script.matches("(?s).*fitViewerToScreen\\(\\);\\R\\s+return;.*"));
        assertTrue(script.contains("!viewerState.multiPointerGesture"));
        assertTrue(script.contains("event.key === 'Escape'"));
        assertTrue(script.contains("element.focus({preventScroll: true})"));
        assertTrue(script.matches("(?s).*closeMermaidViewer\\(\\);\\R\\s+configureMermaid\\(\\);.*"));
    }

    @Test
    void viewerUsesImagePreviewStyleControlsWithoutZoomToolbar() throws IOException {
        String script = readResource("static/js/article-mermaid.js");
        String stylesheet = readResource("static/css/article-mermaid.css");

        // 2026-10-09 用户要求：和看大图一样，没有关闭按钮，点图外空白处关闭
        assertFalse(script.contains("createViewerButton("), "全屏查看不再有按钮");
        assertFalse(stylesheet.contains(".article-mermaid-viewer-close"));
        assertTrue(script.contains("if (isOutsideDiagram(event.clientX, event.clientY)) {\n                closeMermaidViewer();"));
        assertTrue(script.contains("dialog.focus({preventScroll: true})"));
        assertTrue(script.contains("双指缩放，拖动查看，双击恢复默认大小，点空白处关闭"));
        assertFalse(script.contains("createViewerButton('zoom-in'"));
        assertFalse(script.contains("createViewerButton('zoom-out'"));
        assertFalse(script.contains("createViewerButton('reset'"));
        assertFalse(stylesheet.contains(".article-mermaid-viewer-controls"));
        assertFalse(stylesheet.contains(".article-mermaid-viewer-scale"));
        assertFalse(stylesheet.contains(".article-mermaid-viewer-hint"));
    }

    @Test
    void inlineDiagramUsesTheDiagramItselfAsTheOnlyViewerTrigger() throws IOException {
        String script = readResource("static/js/article-mermaid.js");
        String stylesheet = readResource("static/css/article-mermaid.css");

        assertFalse(script.contains("createViewerButton('open'"));
        assertFalse(script.contains("article-mermaid-expand"));
        assertFalse(stylesheet.contains(".article-mermaid-expand"));
        assertTrue(script.contains("stage.setAttribute('role', 'button')"));
        assertTrue(script.contains("stage.tabIndex = 0"));
        assertTrue(script.contains("event.key !== 'Enter' && event.key !== ' '"));
        assertTrue(script.contains("openMermaidViewer(figure, stage)"));
    }

    @Test
    void viewerRestoresFocusWithoutMovingTheArticle() throws IOException {
        String script = readResource("static/js/article-mermaid.js");

        assertTrue(script.contains("viewerState.pageScrollX = pagePosition.x"));
        assertTrue(script.contains("viewerState.pageScrollY = pagePosition.y"));
        assertTrue(script.contains(
                "window.PageScrollStability.acquire(\n            'article-mermaid-viewer')"));
        assertTrue(script.contains(
                "window.PageScrollStability.release(viewerState.pageScrollLock)"));
        assertTrue(script.contains("focusWithoutScrolling(returnFocus, pageScrollX, pageScrollY)"));
        assertTrue(script.contains("restorePageScrollPosition(pageScrollX, pageScrollY)"));
    }

    @Test
    void viewerStylesCoverThemesResponsivenessAndAccessibilityPreferences() throws IOException {
        String stylesheet = readResource("static/css/article-mermaid.css");

        assertTrue(stylesheet.contains(".article-mermaid-viewer-viewport"));
        assertTrue(stylesheet.contains("touch-action: none"));
        assertTrue(stylesheet.contains("@media (max-width: 768px)"));
        assertTrue(stylesheet.contains("@media (prefers-reduced-motion: reduce)"));
        assertTrue(stylesheet.contains("@media (prefers-reduced-transparency: reduce)"));
        assertFalse(stylesheet.contains(".article-mermaid-viewer-button:hover"));
        assertFalse(stylesheet.contains(".article-mermaid-viewer-close:hover"));
        assertTrue(stylesheet.contains(":root[data-blog-theme=\"dark\"] .article-mermaid-viewer-viewport"));
        assertTrue(stylesheet.contains("background: #2c333e"));
    }

    @Test
    void articleTemplateUsesCurrentViewerAssets() throws IOException {
        String template = TemplateResources.read("templates/themes/pinghsu/post.html");

        assertTrue(template.contains("/css/article-mermaid.css"));
        assertTrue(template.contains("/js/article-mermaid.js"));
    }

    private String readResource(String path) throws IOException {
        InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new IOException("测试资源不存在: " + path);
        }

        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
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
