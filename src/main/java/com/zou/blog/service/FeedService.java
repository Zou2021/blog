package com.zou.blog.service;

import com.sun.syndication.io.FeedException;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.enums.ArticleStatus;
import com.zou.blog.model.enums.PostType;
import com.zou.blog.service.support.CommentCacheInvalidator;
import com.zou.blog.util.MaydayUtil;
import com.github.pagehelper.PageInfo;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * RSS 全文（最近 N 篇）。
 *
 * <p>订阅器每隔几分钟轮询一次，原来每次都要把 20 篇全文重新拼成约 800 KB 的 XML（日志 p50 0.7 s、p95 1.4 s），
 * 连最后只回 304 的请求也要先拼完才能算 ETag。放进 articles 缓存：文章增删改、改设置都会整体清掉它，
 * 没变时直接复用 XML 与 ETag。</p>
 */
@Service
public class FeedService {

    private final ArticleService articleService;

    public FeedService(ArticleService articleService) {
        this.articleService = articleService;
    }

    @Cacheable(value = CommentCacheInvalidator.ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), 'rss_feed', #limit}")
    public Feed build(int limit) throws FeedException {
        ArticleCustom query = new ArticleCustom();
        query.setArticleStatus(ArticleStatus.PUBLISH.getStatus());
        query.setArticlePost(PostType.POST_TYPE_POST.getValue());
        PageInfo<ArticleCustom> page = articleService.findPageArticle(0, limit, query);
        List<ArticleCustom> articles = page.getList();
        String xml = MaydayUtil.buildRss(articles);
        String etag = "\"" + DigestUtils.md5DigestAsHex(xml.getBytes(StandardCharsets.UTF_8)) + "\"";
        return new Feed(xml, etag);
    }

    public static final class Feed {
        private final String xml;
        private final String etag;

        public Feed(String xml, String etag) {
            this.xml = xml;
            this.etag = etag;
        }

        public String getXml() { return xml; }

        public String getEtag() { return etag; }
    }
}
