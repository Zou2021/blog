package com.zou.blog.service;

import com.zou.blog.model.domain.ArticleCustom;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArticleContextFormatterTest {

    private final ArticleContextFormatter formatter = new ArticleContextFormatter();

    @Test
    void keepsTheCompleteMarkdownIncludingTheTail() {
        ArticleCustom article = new ArticleCustom();
        String tailMarker = "TAIL_FACT_文章最后的关键结论";
        article.setArticleContentMd("# 开头\n\n" + repeat("正文内容", 5000) + "\n\n## 结尾\n" + tailMarker);

        String context = formatter.format(article);

        assertTrue(context.length() > 20000);
        assertTrue(context.contains(tailMarker));
        assertTrue(context.endsWith(tailMarker));
    }

    @Test
    void preservesUsefulHtmlStructureAndRemovesExecutableNodes() {
        ArticleCustom article = new ArticleCustom();
        article.setArticleContent("<h2>部署步骤</h2>"
                + "<p>先准备配置。</p>"
                + "<ul><li>创建数据库</li><li>启动服务</li></ul>"
                + "<pre><code class=\"language-java\">public class App {\n}</code></pre>"
                + "<table><tr><th>环境</th><th>端口</th></tr><tr><td>生产</td><td>8091</td></tr></table>"
                + "<script>SHOULD_NOT_APPEAR</script>");

        String context = formatter.format(article);

        assertTrue(context.contains("## 部署步骤"));
        assertTrue(context.contains("- 创建数据库"));
        assertTrue(context.contains("- 启动服务"));
        assertTrue(context.contains("~~~java"));
        assertTrue(context.contains("public class App"));
        assertTrue(context.contains("环境 | 端口"));
        assertTrue(context.contains("生产 | 8091"));
        assertFalse(context.contains("SHOULD_NOT_APPEAR"));
    }

    private String repeat(String value, int count) {
        StringBuilder result = new StringBuilder(value.length() * count);
        for (int i = 0; i < count; i++) {
            result.append(value);
        }
        return result.toString();
    }
}
