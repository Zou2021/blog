package com.zou.blog.service;

import com.zou.blog.mapper.custom.SiteSidebarMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 流萤主题侧栏数据：分类/标签（带文章数）、文章总数、通栏大图（最新一篇有封面的文章）。
 *
 * <p>全部来自数据库里真实的已发布文章；按 10 分钟缓存一份快照，
 * 发文后最迟 10 分钟侧栏跟上。查询失败时沿用上一份快照，页面照常渲染。</p>
 */
@Service
public class SiteSidebarService {

    private static final Logger log = LoggerFactory.getLogger(SiteSidebarService.class);
    private static final long TTL_MILLIS = 10 * 60 * 1000L;

    private final SiteSidebarMapper mapper;
    private volatile Snapshot cached;
    private volatile long cachedAt;

    public SiteSidebarService(SiteSidebarMapper mapper) {
        this.mapper = mapper;
    }

    public Snapshot snapshot() {
        Snapshot current = cached;
        if (current != null && System.currentTimeMillis() - cachedAt < TTL_MILLIS) {
            return current;
        }
        synchronized (this) {
            if (cached != null && System.currentTimeMillis() - cachedAt < TTL_MILLIS) {
                return cached;
            }
            try {
                cached = load();
            } catch (RuntimeException e) {
                log.warn("流萤侧栏统计查询失败，沿用上一份：{}", e.getMessage());
                if (cached == null) {
                    cached = Snapshot.empty();
                }
            }
            cachedAt = System.currentTimeMillis();
            return cached;
        }
    }

    private Snapshot load() {
        Snapshot s = new Snapshot();
        s.categories = items(mapper.categoryCounts());
        s.tags = items(mapper.tagCounts());
        s.recent = items(mapper.recentArticles());
        s.articleCount = mapper.articleCount();
        s.bannerCover = mapper.latestCover();
        return s;
    }

    private static List<Item> items(List<Map<String, Object>> rows) {
        List<Item> list = new ArrayList<>();
        if (rows == null) {
            return Collections.emptyList();
        }
        for (Map<String, Object> row : rows) {
            Object name = row.get("name");
            Object url = row.get("url");
            if (name != null && url != null) {
                list.add(new Item(String.valueOf(name), String.valueOf(url), number(row, "total")));
            }
        }
        return Collections.unmodifiableList(list);
    }

    private static long number(Map<String, Object> row, String key) {
        Object value = row == null ? null : row.get(key);
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }

    public static final class Item {
        private final String name;
        private final String url;
        private final long count;

        Item(String name, String url, long count) {
            this.name = name;
            this.url = url;
            this.count = count;
        }

        public String getName() { return name; }
        public String getUrl() { return url; }
        public long getCount() { return count; }
    }

    public static final class Snapshot {
        private List<Item> categories = Collections.emptyList();
        private List<Item> tags = Collections.emptyList();
        private List<Item> recent = Collections.emptyList();
        private long articleCount;
        private String bannerCover;

        public static Snapshot empty() {
            return new Snapshot();
        }

        public List<Item> getCategories() { return categories; }
        public List<Item> getTags() { return tags; }
        /** 最新 5 篇已发布文章（name = 标题，url = 文章地址），搜索弹层用。 */
        public List<Item> getRecent() { return recent; }
        public long getArticleCount() { return articleCount; }
        /** 最新一篇有封面的文章的封面原图地址；模板用 commons.banner / bannerSmall 取两种尺寸。 */
        public String getBannerCover() { return bannerCover; }
    }
}
