package com.zou.blog.service;

import com.zou.blog.ui.TemplateResources;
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

/**
 * 守住弹幕墙候选池的三条约定。
 *
 * <p>这三条都是 2026-09-17 那次改动的理由本身，回退任何一条都会悄悄废掉收益：
 * 重新出现 ORDER BY RAND() 会让查询既更慢又不可缓存；丢掉 @Cacheable 会退回
 * 每次页面访问查一次库；把投影换回 Comments 实体会让全量下发的体积翻三倍。</p>
 */
class DanmakuCommentPoolContractTest {

    @Test
    void danmakuQueryIsNotRandomOrderedAndStaysIndexFriendly() throws IOException {
        String query = withoutXmlComments(selectBlock(
                readResource("mapper-blog/custom/CommentsMapper.xml"),
                "selectVisibleRootCommentsForDanmaku"))
                .toLowerCase(Locale.ROOT);

        // ORDER BY RAND() 读的行数与全量取回相同，只是多一次排序：实测 1.92ms vs 1.30ms，
        // 而且让结果不确定，@Cacheable 直接失效。
        assertFalse(query.contains("rand()"), "弹幕查询不得使用 ORDER BY RAND()");
        assertTrue(query.contains("order by sort asc, create_time desc, id asc"),
                "排序须与分页列表一致，才能走 idx_comments_blog_visible_parent_sort_time");
        assertTrue(query.contains("parent_id = -1"), "候选池只要一级留言");
        assertTrue(query.contains("#{maxrows}"), "护栏上限必须仍然生效");
    }

    @Test
    void danmakuProjectionShipsOnlyTheFieldsTheWallReads() throws IOException {
        String query = withoutXmlComments(selectBlock(
                readResource("mapper-blog/custom/CommentsMapper.xml"),
                "selectVisibleRootCommentsForDanmaku"))
                .toLowerCase(Locale.ROOT);

        assertTrue(query.contains("com.zou.blog.model.dto.danmakucomment"),
                "必须投影到轻量 DTO，回退成 Comments 实体会带上 14 个 null 字段");

        for (String column : Arrays.asList("id", "nickname", "avatar", "content")) {
            assertTrue(query.contains(column), "弹幕投影缺少字段: " + column);
        }

        // links.html 的 collectMessagesFromRecords 只读这四个；多一个都是白传。
        for (String column : Arrays.asList(
                "create_time", "sort", "parent_name", "province", "is_visible,")) {
            assertFalse(query.contains("            " + column),
                    "弹幕投影不应包含弹幕墙用不到的列: " + column);
        }

        String wall = readResource("templates/themes/pinghsu/links.html");
        String collector = blockBetween(wall,
                "function collectMessagesFromRecords", "return messages;");
        for (String property : Arrays.asList(
                "record.id", "record.nickname", "record.avatar", "record.content")) {
            assertTrue(collector.contains(property),
                    "弹幕墙应读取该属性，否则投影字段可以再收窄: " + property);
        }
    }

    @Test
    void danmakuPoolIsCachedAndNoLongerSampledByTheServer() throws IOException {
        String service = readSource(
                "com/zou/blog/service/impl/CommentServiceImpl.java");
        String method = blockBetween(service,
                "public List<DanmakuComment> listDanmakuRootComments", "}");

        assertTrue(service.contains(
                        "@Cacheable(value = COMMENTS_CACHE_NAME, key = \"'danmaku_roots_' + #blogId\")"),
                "候选池必须走评论缓存，CommentCacheInvalidator 会在留言变更时整体清掉");
        assertTrue(method.contains("DANMAKU_MAX_ROWS"),
                "仍需传入护栏上限，避免极端数据量把整张表拉进内存");

        String controller = readSource(
                "com/zou/blog/web/controller/front/FrontCommentController.java");
        String endpoint = blockBetween(controller,
                "@GetMapping(\"/api/comments/danmaku\")", "}");
        assertFalse(endpoint.contains("limit"),
                "接口不再接受抽样条数，随机由前端洗牌负责");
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
            throw new IOException("Missing source block markers: " + startMarker);
        }
        return source.substring(start, end);
    }

    private String withoutXmlComments(String xml) {
        return xml.replaceAll("(?s)<!--.*?-->", "");
    }

    private String readResource(String path) throws IOException {
        if (path.startsWith("templates/")) return TemplateResources.read(path);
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
