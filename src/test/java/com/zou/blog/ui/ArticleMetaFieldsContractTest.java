package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 文章编辑页上的字段都要在前台有作用。
 *
 * <p>2026-09-22 清查：「开启评论」文章页从不读取（评论区始终开放、后端也不校验），已从文章编辑页去掉，
 * 只在自建页面编辑器保留（page.html 用它决定是否显示评论入口）；「原创/转载」此前只存库、页面上没有，
 * 现在显示在文章头部的信息栏。</p>
 */
class ArticleMetaFieldsContractTest {

    @Test
    void articleEditorsNoLongerOfferTheIneffectiveCommentSwitch() throws IOException {
        for (String page : new String[]{"admin_new_article", "admin_edit_article"}) {
            String html = resource("templates/admin/" + page + ".html");
            assertThat(html).as(page).doesNotContain("name=\"articleComment\"").doesNotContain("开启评论");
            assertThat(html).as(page).contains("name=\"articleType\"");
        }
        // 自建页面还在用
        assertThat(resource("templates/admin/admin_new_page.html")).contains("name=\"articleComment\"");
        assertThat(resource("templates/themes/pinghsu/page.html")).contains("article.articleComment == 0");
        // 旧的第三方评论（Gitalk / Valine）片段没有任何页面引用
        // 其中一份会把整个 options（含 Gitalk 的 clientSecret）序列化进页面脚本，留着就是隐患
        assertThat(resource("templates/admin/module/macros.html"))
                .doesNotContain("th:fragment=\"comment\"")
                .doesNotContain("th:fragment=\"comm_comment\"")
                .doesNotContain("[[${options}]]");
    }

    @Test
    void articlePageShowsWhetherThePostIsOriginalOrARepost() throws IOException {
        String post = resource("templates/themes/pinghsu/post.html");
        int meta = post.indexOf("<div class=\"post-data\" aria-label=\"文章信息\">");
        int type = post.indexOf("post-data-item post-data-type");
        assertThat(meta).isPositive();
        assertThat(type).as("类型标记放在信息栏第一项").isGreaterThan(meta)
                .isLessThan(post.indexOf("<time itemprop=\"datePublished\""));
        assertThat(post).contains("${article.articleType == 1} ? '转载' : '原创'");
        // 两个图标都在 Font Awesome 子集里，不必重新生成字体
        String icons = resource("static/css/fontawesome-subset.css");
        assertThat(icons).contains(".fa-pencil:before").contains(".fa-share-alt:before");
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
