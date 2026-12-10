package com.zou.blog.service.support;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.annotation.Resource;

/** Evicts after the write commits, including tags created by internal service calls. */
@Component
public class TagCacheInvalidator {
    @Resource
    private CacheManager cacheManager;

    public void invalidateAfterCommit(boolean articlesChanged) {
        Runnable clear = () -> {
            clear("tags");
            if (articlesChanged) {
                clear(CommentCacheInvalidator.ARTICLES_CACHE_NAME);
            }
        };
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            clear.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                clear.run();
            }
        });
    }

    private void clear(String name) {
        Cache cache = cacheManager.getCache(name);
        if (cache != null) {
            cache.clear();
        }
    }
}
