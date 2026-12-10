package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 数学公式：后台编辑器在 marked 之前摘出公式（markdown-math.js），前台按需加载 KaTeX 渲染（article-math.js）。
 * 两头缺一个，公式就会被 Markdown 解析坏，或者只剩 TeX 原文。
 */
class ArticleMathContractTest {

    private static final Path RESOURCES = Paths.get("src/main/resources");

    @Test
    void everyEditorProtectsFormulasBeforeMarkdown() throws IOException {
        for (String editor : Arrays.asList("admin_new_article", "admin_edit_article", "admin_new_page", "admin_edit_page")) {
            String html = read("templates/admin/" + editor + ".html");
            int simplemde = html.indexOf("js/simplemde.min.js");
            int math = html.indexOf("@{/js/markdown-math.js}");
            int editorInit = html.indexOf("new SimpleMDE(");
            assertThat(math).as(editor + " 要加载 markdown-math.js").isGreaterThan(simplemde);
            assertThat(math).as(editor + " 要在创建编辑器之前打补丁").isLessThan(editorInit);
        }
        String script = read("static/js/markdown-math.js");
        assertThat(script).contains("root.SimpleMDE.prototype.markdown = function");
        assertThat(script).contains("maskCode(");
    }

    @Test
    void bareUrlsStopBeforeFullWidthPunctuation() throws IOException {
        // 2026-10-05：裸写的网址一直认到下一个空白，「…CompressedOops）。32bit…」整段成了打不开的链接（9 篇 10 处）。
        // 在 marked 之前遇到全角标点就把网址收成 <网址>；结尾的 ** 留在外面，否则加粗配不上对、页面上多出 < >
        String script = read("static/js/markdown-math.js");
        assertThat(script).contains("function guardAutolinks(src)",
                "return restore(markdown.call(this, guardAutolinks(protectedText.text)), protectedText.list);",
                "var FULLWIDTH_PUNCT = /[\\u3000-\\u303f\\uff01-\\uff0f\\uff1a-\\uff20\\uff3b-\\uff40\\uff5b-\\uff65\\u2018\\u2019\\u201c\\u201d\\u2026\\u2014]/;",
                "while (cut > 0 && '*_~'.indexOf(url.charAt(cut - 1)) >= 0) {",
                "re.lastIndex = start + cut;");
    }

    @Test
    void everyArticleTemplateAndThePreviewRenderFormulas() throws IOException {
        for (String template : Arrays.asList("components/article.html", "themes/pinghsu/post.html",
                "themes/paper/page.html", "themes/pictorial/page.html", "themes/bento/page.html",
                "themes/galaxy/page.html", "themes/firefly/page.html", "admin/part/article_preview.html")) {
            assertThat(TemplateResources.read("templates/" + template)).as(template).contains("@{/js/article-math.js}");
        }
        assertThat(read("static/js/admin-article-preview.js")).contains("renderArticleMath(content)");
    }

    @Test
    void katexIsPinnedLoadedOnDemandAndWithoutDuplicateMathml() throws IOException {
        String script = read("static/js/article-math.js");
        assertThat(script).contains("assets.example.com/static-lib/katex@0.18.9/dist/");
        // 没有公式节点就直接返回，不下载 KaTeX
        assertThat(script).containsPattern("if \\(!nodes\\.length\\) \\{\\R\\s+return Promise\\.resolve\\(0\\);");
        // htmlAndMathml 会让复制出来的文本重复一遍公式
        assertThat(script).contains("output: 'html'");
        assertThat(read("../../../../tools/upload-static-libs.sh")).contains("fetch_npm katex 0.18.9");
    }

    private static String read(String relative) throws IOException {
        return new String(Files.readAllBytes(RESOURCES.resolve(relative)), StandardCharsets.UTF_8);
    }
}
