package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-09-22 清查后台：设置了也不生效的项已删除，免得以后又有人去填。
 *
 * <ul>
 *   <li>评论设置整个 tab（Gitalk / Valine）：站点用自建评论，从没读过；库里还存着 GitHub OAuth 的 clientSecret</li>
 *   <li>附件存储位置、首页 LOGO、文章摘要字数：没有任何代码读取</li>
 *   <li>Favicon：前台一直写死 /img/favicon.ico，设置只影响后台标签页</li>
 *   <li>个人说明：前台不显示</li>
 *   <li>主题管理：只有 pinghsu 一套主题，启用不存在的主题反而会把前台弄坏</li>
 * </ul>
 */
class AdminDeadSettingsContractTest {

    @Test
    void optionsPageOffersOnlySettingsThatTakeEffect() throws IOException {
        String options = resource("templates/admin/admin_options.html");
        for (String dead : new String[]{"platform_comment", "comment_gitalk", "comment_valine", "attachment_location",
                "blog_logo", "ico_logo", "post_summary", "href=\"#comment\"", "href=\"#attachment\""}) {
            assertThat(options).as("设置页不应再有 %s", dead).doesNotContain(dead);
        }
        for (String live : new String[]{"blog_name", "blog_url", "blog_footer", "seo_keyword", "seo_describe",
                "index_article", "rss_number", "email_username", "blog_statistics"}) {
            assertThat(options).as("仍在生效的 %s", live).contains("name=\"" + live + "\"");
        }
    }

    @Test
    void adminShellUsesTheSiteFaviconAndListsPagesInsteadOfThemes() throws IOException {
        String macros = resource("templates/admin/module/macros.html");
        assertThat(macros).contains("<link rel=\"shortcut icon\" th:href=\"@{/img/favicon.ico}\"/>");
        assertThat(macros).doesNotContain("href=\"/admin/theme\"");
        assertThat(macros).contains("href=\"/admin/page\"");
        assertThat(getClass().getClassLoader().getResource("templates/admin/admin_theme.html")).isNull();
    }

    @Test
    void profileNoLongerAsksForTheUnusedBio() throws IOException {
        assertThat(resource("templates/admin/admin_user.html")).doesNotContain("userExplain");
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
