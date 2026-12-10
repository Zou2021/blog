package com.zou.blog.service;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class CommentReplyProjectionTest {
    @Test
    void publicReplyQueryDoesNotReturnContactOrModerationFields() throws Exception {
        Configuration configuration = new Configuration();
        String resource = "mapper-blog/custom/CommentsMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        Map<String, Object> params = new HashMap<>();
        params.put("rootId", 1);
        params.put("visibleStatuses", Arrays.asList(1, 4));
        String sql = configuration.getMappedStatement(
                "com.zou.blog.mapper.custom.CommentsMapper.selectVisibleReplyTree")
                .getBoundSql(params).getSql();
        String projection = sql.substring(sql.lastIndexOf("SELECT"), sql.lastIndexOf("FROM comment_tree"));
        assertTrue(projection.contains("parent_name"));
        assertTrue(projection.contains("content"));
        for (String privateField : Arrays.asList("email", "ip", "audit_status", "audit_reason")) {
            for (String column : projection.replaceFirst("SELECT", "").split(",")) {
                assertNotEquals(privateField, column.trim(), privateField);
            }
        }
    }
}
