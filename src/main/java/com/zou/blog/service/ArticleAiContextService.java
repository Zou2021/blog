package com.zou.blog.service;

import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.enums.ArticleStatus;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Date;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads the authoritative article and caches its normalized AI context.
 */
@Service
public class ArticleAiContextService {

    @Resource
    private ArticleService articleService;

    @Resource
    private ArticleContextFormatter articleContextFormatter;

    /** 缓存的是格式化后的整篇正文，条数必须封顶，否则热点文章一多就长期占着堆。 */
    private static final int MAX_CACHED_ARTICLES = 64;

    private final Map<Integer, CachedArticleContext> cache = new ConcurrentHashMap<>();

    public ArticleAiContext load(Integer articleId) {
        if (articleId == null) {
            throw new IllegalArgumentException("文章ID不能为空");
        }

        ArticleCustom article = articleService.findByArticleId(articleId);
        if (article == null || !ArticleStatus.PUBLISH.getStatus().equals(article.getArticleStatus())) {
            cache.remove(articleId);
            throw new IllegalArgumentException("文章不存在或已被删除");
        }

        String version = buildVersion(article);
        CachedArticleContext cached = cache.get(articleId);
        if (cached != null && cached.version.equals(version)) {
            return cached.context;
        }

        String content = articleContextFormatter.format(article);
        if (content.isEmpty()) {
            cache.remove(articleId);
            throw new IllegalArgumentException("文章内容为空，无法进行对话");
        }

        ArticleAiContext context = new ArticleAiContext(
                article.getId(), article.getArticleTitle(), content, version);
        if (cache.size() >= MAX_CACHED_ARTICLES && !cache.containsKey(articleId)) {
            // 简单的容量控制：满了就整体丢弃重建，正文都能从 articleService 的缓存里重新格式化出来
            cache.clear();
        }
        cache.put(articleId, new CachedArticleContext(version, context));
        return context;
    }

    private String buildVersion(ArticleCustom article) {
        Date updatedAt = article.getArticleUpdatetime();
        Date publishedAt = article.getArticleNewstime();
        long timestamp = updatedAt != null
                ? updatedAt.getTime()
                : publishedAt != null ? publishedAt.getTime() : 0L;
        return timestamp + ":"
                + Objects.hashCode(article.getArticleTitle()) + ":"
                + Objects.hashCode(article.getArticleContentMd()) + ":"
                + Objects.hashCode(article.getArticleContent());
    }

    public static final class ArticleAiContext {
        private final Integer articleId;
        private final String title;
        private final String content;
        private final String version;

        private ArticleAiContext(Integer articleId, String title, String content, String version) {
            this.articleId = articleId;
            this.title = title == null ? "" : title.trim();
            this.content = content;
            this.version = version;
        }

        public Integer getArticleId() {
            return articleId;
        }

        public String getTitle() {
            return title;
        }

        public String getContent() {
            return content;
        }

        public String getVersion() {
            return version;
        }
    }

    private static final class CachedArticleContext {
        private final String version;
        private final ArticleAiContext context;

        private CachedArticleContext(String version, ArticleAiContext context) {
            this.version = version;
            this.context = context;
        }
    }
}
