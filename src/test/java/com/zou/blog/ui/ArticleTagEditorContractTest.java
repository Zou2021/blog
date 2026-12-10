package com.zou.blog.ui;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.zou.blog.model.domain.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ArticleTagEditorContractTest {

    @Test
    void createAndEditEditorsAllowSelectingTypedTagsWithExplicitNewToken() throws IOException {
        assertTagCreationContract(readResource("templates/admin/admin_new_article.html"));
        assertTagCreationContract(readResource("templates/admin/admin_edit_article.html"));
    }

    @Test
    void tagManagementPageDisplaysDuplicateAndSuccessFeedback() throws IOException {
        String template = readResource("templates/admin/admin_tag.html");

        assertTrue(template.contains("role=\"alert\" th:if=\"${error}\""));
        assertTrue(template.contains("role=\"status\" th:if=\"${message}\""));
    }

    @Test
    void schemaAndManualMigrationKeepDatabaseBackedUniquenessContract() throws IOException {
        String schema = readFileResource("myblog.sql");
        String mapper = readResource("mapper-blog/generator/TagMapper.xml");
        String migration = readFileResource("db/manual/20260828_add_tag_unique_constraints.sql");

        // 快照可能由 Navicat（UNIQUE INDEX）或 mysqldump（UNIQUE KEY）导出，
        // 两种写法在 MySQL 里等价，契约要的是唯一性被记录下来。
        assertTrue(hasUniqueIndex(schema, "UK_MAYDAY_TAG_NAME"), "快照缺少标签名唯一约束");
        assertTrue(hasUniqueIndex(schema, "UK_MAYDAY_TAG_URL"), "快照缺少标签路径唯一约束");
        assertTrue(migration.contains("ADD CONSTRAINT UK_MAYDAY_TAG_NAME UNIQUE (tag_name)"));
        assertTrue(migration.contains("ADD CONSTRAINT UK_MAYDAY_TAG_URL UNIQUE (tag_url)"));
        assertTrue(mapper.contains("useGeneratedKeys=\"true\" keyProperty=\"tagId\""));
    }

    @Test
    void newTagsAlwaysUseDatabaseAutoIncrementWithoutSubmittingAnOrmGeneratedId() throws Exception {
        TableId tableId = Tag.class.getDeclaredField("tagId").getAnnotation(TableId.class);
        assertEquals("tag_id", tableId.value());
        assertEquals(IdType.AUTO, tableId.type());

        String mapper = readResource("mapper-blog/generator/TagMapper.xml");
        int start = mapper.indexOf("<insert id=\"insert\"");
        int end = mapper.indexOf("</insert>", start);
        String insert = mapper.substring(start, end);
        assertTrue(insert.contains("insert into mayday_tag (tag_name, tag_url"));
        assertTrue(insert.contains("useGeneratedKeys=\"true\""));
        assertFalse(insert.contains("#{tagId"));
        assertFalse(insert.contains("(tag_id"));
    }

    private void assertTagCreationContract(String template) {
        assertTrue(template.contains("data-placeholder=\"选择或输入标签，按回车创建\""));
        assertTrue(template.contains("未存在的标签可直接输入，按回车加入文章"));
        assertTrue(template.contains("tags: true"));
        assertTrue(template.contains("createTag: function (params)"));
        assertTrue(template.contains("id: 'new:' + term"));
        assertTrue(template.contains("item.text + '（新标签）'"));
    }

    private String readResource(String path) throws IOException {
        InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new IOException("Missing test resource: " + path);
        }
        return read(input);
    }

    private static boolean hasUniqueIndex(String schema, String name) {
        return schema.contains("UNIQUE INDEX `" + name + "`")
                || schema.contains("UNIQUE KEY `" + name + "`");
    }

    private String readFileResource(String path) throws IOException {
        java.nio.file.Path file = java.nio.file.Paths.get(path);
        if (!java.nio.file.Files.exists(file)) {
            file = java.nio.file.Paths.get("blog").resolve(path);
        }
        try (InputStream input = java.nio.file.Files.newInputStream(file)) {
            return read(input);
        }
    }

    private String read(InputStream input) throws IOException {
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
