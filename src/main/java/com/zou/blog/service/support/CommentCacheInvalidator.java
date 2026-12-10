package com.zou.blog.service.support;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.annotation.Resource;
import java.util.Arrays;
import java.util.List;

/**
 * 统一失效评论相关的 Spring Cache。
 *
 * <p>通过 CacheManager 处理当前的内存缓存，也兼容未来切换到 Redis
 * CacheManager；事务内调用时只在提交成功后清理。</p>
 */
@Slf4j
@Component
public class CommentCacheInvalidator {

    public static final String ARTICLES_CACHE_NAME = "articles";
    public static final String COMMENTS_CACHE_NAME = "comments";

    private static final List<String> COMMENT_CACHE_NAMES = Arrays.asList(
            ARTICLES_CACHE_NAME,
            COMMENTS_CACHE_NAME
    );

    @Resource
    private CacheManager cacheManager;

    public void invalidateAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            clearNow();
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                clearNow();
            }
        });
    }

    void clearNow() {
        for (String cacheName : COMMENT_CACHE_NAMES) {
            Cache cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                cache.clear();
                log.debug("Comment-related Spring Cache cleared: {}", cacheName);
            }
        }
    }
}
