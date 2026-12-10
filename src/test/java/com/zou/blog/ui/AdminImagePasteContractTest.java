package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 文章编辑器粘贴图片直接传七牛（/admin/article/image），不再走旧的本地附件上传。
 *
 * <p>两套处理器同时挂在编辑器上会一张图传两次，所以文章页不能再挂 inline-attachment；
 * 自建页面编辑器没动，仍用它。</p>
 */
class AdminImagePasteContractTest {

    @Test
    void articleEditorsUseTheQiniuPasteUploaderOnly() throws IOException {
        for (String page : new String[]{"admin_new_article", "admin_edit_article"}) {
            String html = resource("templates/admin/" + page + ".html");
            assertThat(html).as(page)
                    .contains("<script th:src=\"@{/js/admin-image-paste.js}\"></script>")
                    .contains("AdminImagePaste.attach(simplemde.codemirror);")
                    .doesNotContain("inline-attachment")
                    .doesNotContain("adminInlineAttachmentOptions()");
            // 图没传完就保存，正文里会留下占位符
            assertThat(resource("static/js/admin-editor-form.js").indexOf("AdminImagePaste.pending() > 0")).as(page)
                    .isPositive()
                    .isLessThan(resource("static/js/admin-editor-form.js").indexOf("renderMarkdown(contentMd)"));
        }
        assertThat(resource("templates/admin/admin_new_page.html")).contains("adminInlineAttachmentOptions()");
    }

    @Test
    void uploaderPostsToTheQiniuEndpointWithCsrfAndKeepsUndoHistory() throws IOException {
        String js = resource("static/js/admin-image-paste.js");
        assertThat(js).contains("'/admin/article/image'")
                .contains("window.blogCsrfHeader")
                .contains("cm.replaceRange(")
                .doesNotContain("setValue(");
    }

    @Test
    void multipartLimitFitsARetinaScreenshot() throws IOException {
        assertThat(resource("blog.yml")).contains("max-file-size: 20MB");
    }

    private String resource(String path) throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
