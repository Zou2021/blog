package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 附件管理改为直接管理七牛 img/：侧边栏入口、旧地址跳转、删除要邮箱验证码且只对一次登录有效。
 */
class AdminImageLibraryContractTest {

    private static final String MAIN = "src/main/";

    @Test
    void sidebarLinksToTheQiniuLibraryAndTheOldPageRedirects() throws IOException {
        assertThat(read("resources/templates/admin/module/macros.html")).contains("href=\"/admin/image\"");
        assertThat(read("java/com/zou/blog/web/controller/admin/AttachmentController.java"))
                .contains("return \"redirect:/admin/image\";");
        assertThat(Files.exists(Paths.get(MAIN + "resources/templates/admin/admin_attachment.html"))).isFalse();
    }

    @Test
    void loginClearsThePreviousDeleteVerification() throws IOException {
        String admin = read("java/com/zou/blog/web/controller/admin/AdminController.java");
        int rotate = admin.indexOf("request.changeSessionId();");
        int reset = admin.indexOf("ImageDeleteVerifier.resetOnLogin(");
        assertThat(rotate).isPositive();
        assertThat(reset).isGreaterThan(rotate);
    }

    @Test
    void pageEscapesNamesAndPostsThroughTheCsrfProtectedAjaxSetup() throws IOException {
        String js = read("resources/static/js/admin-image-library.js");
        assertThat(js).contains("escapeHtml(card.getAttribute('data-key'))")
                .contains("escapeHtml(line)")
                .contains("$.post('/admin/image/delete'")
                .contains("$.post('/admin/image/delete-code')");
        String html = read("resources/templates/admin/admin_image.html");
        assertThat(html).contains("th:replace=\"~{admin/module/macros :: comm}\"")
                .doesNotContain("th:utext");
    }

    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(Paths.get(MAIN + path)), StandardCharsets.UTF_8);
    }
}
