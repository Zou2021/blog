package com.zou.blog.service.image;

import com.zou.blog.config.QiniuCoverProperties;
import java.util.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Source rows and their file references are updated in the same transaction. */
@Service
public class ImageUsageIndex implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final QiniuCoverProperties props;
    private final TransactionTemplate transactions;

    public ImageUsageIndex(
            JdbcTemplate jdbc, QiniuCoverProperties props, PlatformTransactionManager tx) {
        this.jdbc = jdbc;
        this.props = props;
        this.transactions = new TransactionTemplate(tx);
    }

    public void article(int id) {
        refresh(true, id);
    }

    public void comment(int id) {
        refresh(false, id);
    }

    public void removeArticleComments(int blogId) {
        jdbc.update(
                "DELETE FROM blog_image_usage WHERE kind IN ('C','V') AND source_id IN "
                        + "(SELECT id FROM article_comments WHERE blog_id=?)",
                blogId);
    }

    private void refresh(boolean article, int id) {
        List<Map<String, Object>> rows =
                jdbc.queryForList(
                        article
                                ? "SELECT article_thumbnail,article_content,article_content_md FROM mayday_article WHERE id=? FOR UPDATE"
                                : "SELECT avatar,content FROM article_comments WHERE id=? FOR UPDATE",
                        id);
        String kind = article ? "A" : "C";
        jdbc.update(
                "DELETE FROM blog_image_usage WHERE kind IN (?,?) AND source_id=?",
                kind,
                article ? "A" : "V",
                id);
        if (rows.isEmpty()) return;
        List<Object[]> values = new ArrayList<>();
        // The empty key records that a source with zero references has already been indexed.
        values.add(new Object[] {kind, id, ""});
        Set<String> content = new LinkedHashSet<>();
        for (Map.Entry<String, Object> field : rows.get(0).entrySet()) {
            if (field.getValue() == null) continue;
            Set<String> keys =
                    ImageUrlKeys.extract(
                            field.getValue().toString(),
                            props.getImage().getDomain(),
                            props.getImage().getPrefix());
            if ("avatar".equalsIgnoreCase(field.getKey())) {
                for (String key : keys)
                    if (key.length() <= 750) values.add(new Object[] {"V", id, key});
            } else content.addAll(keys);
        }
        for (String key : content)
            if (key.length() <= 750) values.add(new Object[] {kind, id, key});
        jdbc.batchUpdate(
                "INSERT INTO blog_image_usage(kind,source_id,object_key) VALUES(?,?,?)", values);
    }

    @Override
    public void run(ApplicationArguments args) {
        for (boolean article : new boolean[] {true, false}) {
            long cursor = -2147483649L;
            String table = article ? "mayday_article" : "article_comments",
                    kind = article ? "A" : "C";
            while (true) {
                List<Integer> ids =
                        jdbc.queryForList(
                                "SELECT s.id FROM "
                                        + table
                                        + " s WHERE s.id>? AND NOT EXISTS (SELECT 1 FROM blog_image_usage r "
                                        + "WHERE r.source_id=s.id AND r.kind=? AND r.object_key='') ORDER BY s.id LIMIT 100",
                                Integer.class,
                                cursor,
                                kind);
                if (ids.isEmpty()) break;
                transactions.executeWithoutResult(tx -> {
                    for (Integer id : ids) refresh(article,id);
                });
                cursor=ids.get(ids.size()-1);
            }
        }
    }

    public Set<String> usedKeys() {
        return new HashSet<>(
                jdbc.queryForList(
                        "SELECT DISTINCT object_key FROM blog_image_usage WHERE object_key<>''",
                        String.class));
    }

    public Map<String, ImageReferences> read(String key) {
        return readKeys(key == null ? null : Collections.singleton(key));
    }

    public Map<String, ImageReferences> readKeys(Collection<String> keys) {
        if (keys != null && keys.isEmpty()) return Collections.emptyMap();
        Map<String, ImageReferences> result = new HashMap<>();
        String sql =
                "SELECT r.object_key,r.kind,r.source_id,a.article_title,a.article_status FROM blog_image_usage r "
                        + "LEFT JOIN mayday_article a ON r.kind='A' AND a.id=r.source_id "
                        + "LEFT JOIN article_comments c ON r.kind IN ('C','V') AND c.id=r.source_id "
                        + "WHERE (a.id IS NOT NULL OR c.id IS NOT NULL) AND "
                        + (keys == null
                                ? "r.object_key<>''"
                                : "r.object_key IN ("
                                        + String.join(",", Collections.nCopies(keys.size(), "?"))
                                        + ")")
                        + " ORDER BY r.kind,r.source_id";
        jdbc.query(
                sql,
                (org.springframework.jdbc.core.RowCallbackHandler)
                        row -> {
                            ImageReferences refs =
                                    result.computeIfAbsent(
                                            row.getString(1), k -> new ImageReferences());
                            switch (row.getString(2)) {
                                case "A":
                                    refs.addArticle(
                                            new ImageReferences.ArticleRef(
                                                    row.getInt(3),
                                                    row.getString(4),
                                                    row.getInt(5)));
                                    break;
                                case "V":
                                    refs.addCommentAvatar();
                                    break;
                                default:
                                    refs.addComment(row.getInt(3));
                            }
                        },
                keys == null ? new Object[0] : keys.toArray());
        return result;
    }
}
