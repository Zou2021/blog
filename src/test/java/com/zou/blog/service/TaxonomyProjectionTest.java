package com.zou.blog.service;

import com.zou.blog.model.domain.Category;
import com.zou.blog.model.domain.Tag;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TaxonomyProjectionTest {
    @Test
    void realMyBatisQueriesKeepSummaryColumnsAndFilterBindingsWithoutLongText() throws Exception {
        Configuration configuration = new Configuration();
        String resource = "mapper-blog/custom/ArticleMapperCustom.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        Category category = new Category();
        category.setCategoryUrl("java");
        Tag tag = new Tag();
        tag.setTagUrl("java");
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("category", category);
        parameters.put("tag", tag);
        parameters.put("status", 0);
        for (String method : new String[]{"findArtileByCategory", "findArtileByTag"}) {
            BoundSql bound = configuration.getMappedStatement("com.zou.blog.mapper.custom.ArticleMapperCustom." + method)
                    .getBoundSql(parameters);
            String sql = bound.getSql();
            assertFalse(sql.contains("SELECT *"));
            assertFalse(sql.contains("article_content"));
            for (String column : new String[]{"id", "article_title", "article_summary", "article_thumbnail",
                    "article_url", "article_views", "article_newstime", "article_updatetime"}) {
                assertTrue(sql.contains(column), column);
            }
            assertTrue(sql.contains("ORDER BY article_updatetime DESC,article_newstime DESC"));
            assertEquals(2, bound.getParameterMappings().size());
            assertEquals("status", bound.getParameterMappings().get(1).getProperty());
        }
    }
}
