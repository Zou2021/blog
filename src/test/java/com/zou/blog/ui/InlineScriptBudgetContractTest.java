package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 前台页面的脚本放在 /js/extracted/ 下的带哈希外部文件里，浏览器缓存一年。
 *
 * <p>2026-09-22 之前文章页 307 KB 的 HTML 里有 261 KB 是内联脚本，每看一篇文章都要重下一遍
 * （gzip 后 54 KB，正文才 2.6 KB）；服务器出口只有约 4 Mbps。新增脚本请写成外部文件，
 * 必须内联的（依赖模板变量）只放几行配置。</p>
 */
class InlineScriptBudgetContractTest {

    private static final Pattern INLINE_SCRIPT = Pattern.compile("<script(?![^>]*\\bsrc=)[^>]*>(.*?)</script>", Pattern.DOTALL);

    @Test
    void frontPagesKeepInlineJavaScriptSmall() throws IOException {
        for (String page : new String[]{"post", "links", "header", "index", "footer", "archives"}) {
            String html = resource("templates/themes/pinghsu/" + page + ".html");
            int inline = 0;
            Matcher m = INLINE_SCRIPT.matcher(html);
            while (m.find()) {
                inline += m.group(1).getBytes(StandardCharsets.UTF_8).length;
            }
            assertThat(inline).as("%s.html 的内联脚本总量（字节）", page).isLessThan(12 * 1024);
        }
    }

    @Test
    void articleAssistantReadsTheArticleIdFromASmallInlineConfig() throws IOException {
        String post = TemplateResources.read("templates/themes/pinghsu/post.html");
        assertThat(post).contains("window.BLOG_POST_ARTICLE_ID = [[${article?.id}]];");
        assertThat(resource("static/js/article-ai-chat.js"))
                .contains("var articleId = window.BLOG_POST_ARTICLE_ID;")
                .doesNotContain("[[${");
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
