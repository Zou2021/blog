package com.zou.blog.service;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomeArticleProjectionContractTest {

    @Test
    void homeProjectionExcludesArticleBodiesAndSelectsEverySummaryField()
            throws IOException {
        String mapper = withoutXmlComments(readResource(
                "mapper-blog/custom/ArticleMapperCustom.xml"));
        String query = selectBlock(mapper, "findHomePageArticle")
                .toLowerCase(Locale.ROOT);

        assertFalse(query.contains("ma.*"));
        assertFalse(query.contains("article_content"));
        assertFalse(query.contains("article_content_md"));

        for (String field : Arrays.asList(
                "ma.id",
                "ma.article_title",
                "ma.article_url",
                "ma.article_summary",
                "ma.article_thumbnail",
                "ma.article_newstime",
                "ma.article_views",
                "as categorysname",
                "as categorysurl")) {
            assertTrue(query.contains(field), "首页投影缺少字段: " + field);
        }
    }

    @Test
    void homeTemplateFieldsAreBackedByTheSummaryProjection()
            throws IOException {
        String mapper = withoutXmlComments(readResource(
                "mapper-blog/custom/ArticleMapperCustom.xml"));
        String query = selectBlock(mapper, "findHomePageArticle")
                .toLowerCase(Locale.ROOT);
        String template = readResource(
                "templates/themes/pinghsu/index.html");

        assertTemplateField(template, query, "articleTitle", "ma.article_title");
        assertTemplateField(template, query, "articleUrl", "ma.article_url");
        assertTemplateField(template, query, "articleSummary", "ma.article_summary");
        assertTemplateField(template, query, "articleThumbnail", "ma.article_thumbnail");
        assertTemplateField(template, query, "articleNewstime", "ma.article_newstime");
        assertTemplateField(template, query, "articleViews", "ma.article_views");
        assertTemplateField(template, query, "categorysName", "as categorysname");
    }

    @Test
    void indexPaginationUsesTheSummaryQueryWhileTheFullQueryRemainsAvailable()
            throws IOException {
        String controller = readSource(
                "com/zou/blog/web/controller/front/IndexController.java");
        String pageMethod = blockBetween(
                controller,
                "@GetMapping(value = \"page/{page}\")",
                "@GetMapping(value = \"archives\")");

        assertTrue(pageMethod.contains("articleService.findHomePageArticle("));
        assertFalse(pageMethod.contains("articleService.findPageArticle("));

        String mapper = withoutXmlComments(readResource(
                "mapper-blog/custom/ArticleMapperCustom.xml"));
        assertTrue(mapper.contains("<select id=\"findPageArticle\""));
        // RSS 全文的构建 2026-09-29 移到了带缓存的 FeedService
        String feedService = readSource("com/zou/blog/service/FeedService.java");
        assertTrue(feedService.contains("articleService.findPageArticle("),
                "RSS 所需的带正文查询调用必须保留");
    }

    @Test
    void adminListsUseTheSummaryQueryAndTheFeedQueryAvoidsWholeRowGrouping() throws IOException {
        // 10-07：后台文章 / 页面列表、仪表盘只显示标题、时间、分类标签，以前却把每篇的正文和 Markdown 一起取出来再 GROUP BY，
        // 冷启动时 1 秒多进慢查询日志
        for (String controller : new String[]{"AdminController", "ArticleController", "PageController"}) {
            String source = readSource("com/zou/blog/web/controller/admin/" + controller + ".java");
            assertFalse(source.contains("articleService.findPageArticle("), controller + " 列表不需要正文");
        }
        String mapper = withoutXmlComments(readResource("mapper-blog/custom/ArticleMapperCustom.xml"));
        String feedQuery = selectBlock(mapper, "findPageArticle");
        assertFalse(feedQuery.contains("ma.*"), "RSS 查询要列出所需字段");
        assertFalse(feedQuery.contains("article_content_md"), "RSS 用不到 Markdown 原文");
        assertFalse(feedQuery.contains("GROUP BY"), "带 LONGTEXT 的整行不能进分组临时表");
        assertTrue(feedQuery.contains("ma.article_content"));
    }

    private void assertTemplateField(
            String template, String query, String property, String column) {
        assertTrue(template.contains("article." + property),
                "首页模板应读取属性: " + property);
        assertTrue(query.contains(column),
                "首页投影应提供列: " + column);
    }

    private String selectBlock(String mapper, String id) throws IOException {
        String marker = "<select id=\"" + id + "\"";
        int start = mapper.indexOf(marker);
        if (start < 0) {
            throw new IOException("Missing mapper select: " + id);
        }
        int end = mapper.indexOf("</select>", start);
        if (end < 0) {
            throw new IOException("Unterminated mapper select: " + id);
        }
        return mapper.substring(start, end + "</select>".length());
    }

    private String blockBetween(String source, String startMarker, String endMarker)
            throws IOException {
        int start = source.indexOf(startMarker);
        int end = source.indexOf(endMarker, start);
        if (start < 0 || end < 0) {
            throw new IOException("Missing source block markers");
        }
        return source.substring(start, end);
    }

    private String withoutXmlComments(String xml) {
        return xml.replaceAll("(?s)<!--.*?-->", "");
    }

    private String readResource(String path) throws IOException {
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
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private String readSource(String sourcePath) throws IOException {
        Path source = Paths.get("src/main/java").resolve(sourcePath);
        return new String(Files.readAllBytes(source), StandardCharsets.UTF_8);
    }
}
