package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShareCardContractTest {

    @Test
    void dialogKeepsStableAccessibleControls() throws IOException {
        String template = readResource("templates/themes/pinghsu/post.html");
        String dialog = sliceBetween(
                template,
                "<!-- 分享图片弹窗 -->",
                "<div th:replace=\"~{themes/pinghsu/footer :: footer}\">");

        assertTrue(dialog.contains("role=\"dialog\" aria-modal=\"true\""));
        assertTrue(dialog.contains("aria-labelledby=\"shareImageTitle\" aria-hidden=\"true\""));
        assertTrue(dialog.contains("id=\"shareImageTitle\""));
        assertTrue(dialog.contains("role=\"status\""));
        assertTrue(dialog.contains("aria-live=\"polite\""));
        assertTrue(dialog.contains("aria-label=\"关闭分享卡片\""));

        for (String id : new String[]{
                "shareImageModal",
                "shareImagePreviewShell",
                "shareImagePreviewStatus",
                "shareImageCanvas",
                "downloadImageBtn",
                "copyShareLinkBtn",
                "closeShareModalBtn"
        }) {
            assertEquals(1, countOccurrences(dialog, "id=\"" + id + "\""),
                    "Share dialog must expose exactly one #" + id);
        }
    }

    @Test
    void wholePosterFitsOnOneScreenOnDesktopAndPhones() throws IOException {
        // 2026-10-03 重做：弹窗只装海报和两个按钮，海报按屏幕高度（手机再加宽度）等比缩放，不再在框里滚；
        // 云笺（模板里内联 post-head.css）和另外五套（components.css）是同一套写法
        String[] sources = {readResource("templates/themes/pinghsu/post.html"), readResource("static/css/themes/shared/components.css")};
        for (String css : sources) {
            assertTrue(css.contains("width: calc(min(600px, 100dvh - 196px) * .625) !important;"));
            assertTrue(css.contains("height: min(600px, 100dvh - 196px) !important;"));
            // 不认 dvh 的旧内核先吃前一组 vh
            assertTrue(css.indexOf("height: min(600px, 100vh - 196px) !important;")
                    < css.indexOf("height: min(600px, 100dvh - 196px) !important;"));
            assertTrue(ruleBody(css, ".share-image-body {").contains("flex-direction: column;"));

            int mobileStart = css.indexOf("@media (max-width: 767px)", css.indexOf("height: min(600px, 100dvh - 196px) !important;"));
            String mobile = css.substring(mobileStart);
            assertTrue(ruleBody(mobile, ".share-image-modal {").contains("align-items: flex-end;"));
            assertTrue(ruleBody(mobile, ".share-image-content {").contains("border-radius: 22px 22px 0 0;"));
            assertTrue(mobile.contains("height: min(600px, 100dvh - 170px - env(safe-area-inset-bottom, 0px), (100vw - 32px) * 1.6) !important;"));
            assertTrue(ruleBody(mobile, ".share-image-body {").contains("env(safe-area-inset-bottom, 0px)"));

            for (String gone : new String[]{".share-image-side", ".share-image-tip", ".share-image-description", "max-height: calc(94dvh - 218px);"}) {
                assertEquals(-1, css.indexOf(gone), gone);
            }
        }
        String dialog = sliceBetween(readResource("templates/themes/pinghsu/post.html"), "<!-- 分享图片弹窗 -->",
                "<div th:replace=\"~{themes/pinghsu/footer :: footer}\">");
        for (String copy : new String[]{"生成分享海报，或复制链接发送给朋友", "把好内容分享给朋友", "二维码已放入海报"}) {
            assertEquals(-1, dialog.indexOf(copy), copy);
        }
    }

    @Test
    void posterExportStaysHighResolutionAndWaitsUntilGenerationFinishes() throws IOException {
        String template = readResource("templates/themes/pinghsu/post.html");
        String dialog = sliceBetween(
                template,
                "<!-- 分享图片弹窗 -->",
                "<div th:replace=\"~{themes/pinghsu/footer :: footer}\">");
        String generator = sliceBetween(
                template,
                "function generateShareImage()",
                "function fitCanvasText");
        String showModal = sliceBetween(
                template,
                "function showShareImageModal()",
                "function closeShareImageModal()");

        int width = numericAssignment(generator, "width");
        int height = numericAssignment(generator, "height");
        int pixelRatio = numericAssignment(generator, "pixelRatio");
        assertEquals(375, width);
        assertEquals(600, height);
        assertEquals(2, pixelRatio);
        assertEquals(750, width * pixelRatio);
        assertEquals(1200, height * pixelRatio);
        assertTrue(dialog.contains(
                "<canvas id=\"shareImageCanvas\" width=\"375\" height=\"600\""));
        assertTrue(generator.contains("canvas.width = width * pixelRatio;"));
        assertTrue(generator.contains("canvas.height = height * pixelRatio;"));
        assertTrue(generator.contains("correctLevel: QRCode.CorrectLevel.M"));

        assertTrue(template.contains("link.download = '分享卡片.png';"));
        assertTrue(template.contains("canvas.toDataURL('image/png')"));
        assertTrue(dialog.contains(
                "id=\"downloadImageBtn\" class=\"share-image-btn primary\" type=\"button\" disabled"));
        assertTrue(showModal.contains("previewShell.classList.add('is-loading');"));
        assertTrue(showModal.contains("downloadBtn.disabled = true;"));
        assertTrue(showModal.contains("downloadLabel.textContent = '正在生成';"));
        assertTrue(showModal.contains("generateShareImage().then(showPosterImage).finally(function ()"));
        assertTrue(showModal.contains("previewShell.classList.remove('is-loading');"));
        assertTrue(showModal.contains("downloadBtn.disabled = false;"));
        assertTrue(showModal.contains("downloadLabel.textContent = '保存图片';"));
        assertTrue(showModal.indexOf("downloadBtn.disabled = true;")
                < showModal.indexOf("downloadBtn.disabled = false;"));
    }

    @Test
    void posterIsShownAsAnImageSoPhonesCanLongPressToSaveIt() throws IOException {
        // canvas 在微信里长按没有「保存图片」，<a download> 微信也不支持：画好后换成 <img> 显示
        String template = readResource("templates/themes/pinghsu/post.html");
        String showPoster = sliceBetween(template, "function showPosterImage(canvas)", "function closeShareImageModal()");
        assertTrue(showPoster.contains("poster.id = 'shareImagePreviewImg';"));
        assertTrue(showPoster.contains("poster.src = canvas.toDataURL('image/png');"));
        assertTrue(showPoster.contains("canvas.style.display = 'none';"));

        String download = sliceBetween(template, "function downloadShareImage()", "link.click();");
        assertTrue(download.indexOf("/MicroMessenger/i.test(navigator.userAgent)") < download.indexOf("link.download"));
        assertTrue(download.contains("label.textContent = '请长按图片保存';"));

        // 图片和 canvas 共用每一条尺寸规则：云笺（post-head.css）和五套新主题（components.css）10-03 重做后各剩基础、手机两条
        for (String stylesheet : new String[]{"static/css/extracted/pinghsu-post-head.css", "static/css/themes/shared/components.css"}) {
            String css = readResource(stylesheet);
            assertEquals(2, countOccurrences(css, "#shareImageCanvas, #shareImagePreviewImg {"), stylesheet);
            assertEquals(0, countOccurrences(css, "#shareImageCanvas {"), stylesheet);
        }
    }

    private int numericAssignment(String source, String variable) {
        Matcher matcher = Pattern.compile(
                "var\\s+" + Pattern.quote(variable) + "\\s*=\\s*(\\d+)\\s*;")
                .matcher(source);
        assertTrue(matcher.find(), "Missing numeric assignment for " + variable);
        return Integer.parseInt(matcher.group(1));
    }

    private String sliceBetween(String source, String startMarker, String endMarker) {
        int start = source.indexOf(startMarker);
        int end = source.indexOf(endMarker, start + startMarker.length());
        assertTrue(start >= 0, "Missing start marker: " + startMarker);
        assertTrue(end > start, "Missing end marker: " + endMarker);
        return source.substring(start, end);
    }

    private int countOccurrences(String source, String needle) {
        int count = 0;
        int offset = 0;
        while ((offset = source.indexOf(needle, offset)) >= 0) {
            count++;
            offset += needle.length();
        }
        return count;
    }

    private String ruleBody(String stylesheet, String selector) {
        int selectorStart = stylesheet.indexOf(selector);
        int bodyStart = stylesheet.indexOf('{', selectorStart);
        int bodyEnd = stylesheet.indexOf('}', bodyStart);
        assertTrue(selectorStart >= 0, "Missing selector: " + selector);
        assertTrue(bodyStart > selectorStart && bodyEnd > bodyStart,
                "Missing rule body for selector: " + selector);
        return stylesheet.substring(bodyStart + 1, bodyEnd);
    }

    private String readResource(String path) throws IOException {
        if (path.startsWith("templates/")) return TemplateResources.read(path);
        InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new IOException("Missing test resource: " + path);
        }

        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
