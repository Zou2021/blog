package com.zou.blog.config;

import java.util.List;
import java.util.Map;
import org.jsoup.Jsoup;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class ArticleSearchBackfill implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    public ArticleSearchBackfill(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        long after = -2147483649L;
        while (true) {
            List<Map<String, Object>> rows =
                    jdbc.queryForList(
                            "SELECT id,article_content FROM mayday_article "
                                    + "WHERE id > ? AND article_search_text IS NULL ORDER BY id LIMIT 50",
                            after);
            if (rows.isEmpty()) return;
            for (Map<String, Object> row : rows) {
                after = ((Number) row.get("id")).longValue();
                String html = (String) row.get("article_content");
                jdbc.update(
                        "UPDATE mayday_article SET article_search_text=? WHERE id=? AND article_search_text IS NULL",
                        Jsoup.parse(html == null ? "" : html).text(),
                        after);
            }
        }
    }
}
