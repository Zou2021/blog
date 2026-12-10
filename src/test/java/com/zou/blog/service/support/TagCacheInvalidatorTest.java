package com.zou.blog.service.support;

import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.junit.jupiter.api.Assertions.*;

class TagCacheInvalidatorTest {
    @Test
    void evictsOnlyAfterCommitIncludingAConcurrentCacheRefill() {
        ConcurrentMapCacheManager caches = new ConcurrentMapCacheManager("tags", "articles");
        TagCacheInvalidator invalidator = new TagCacheInvalidator();
        ReflectionTestUtils.setField(invalidator, "cacheManager", caches);
        caches.getCache("tags").put("tag", "old");
        caches.getCache("articles").put("page", "old");
        TransactionSynchronizationManager.initSynchronization();
        try {
            invalidator.invalidateAfterCommit(true);
            assertNotNull(caches.getCache("tags").get("tag"));
            caches.getCache("tags").put("tag", "refilled before commit");
            for (TransactionSynchronization callback : TransactionSynchronizationManager.getSynchronizations()) {
                callback.afterCommit();
            }
            assertNull(caches.getCache("tags").get("tag"));
            assertNull(caches.getCache("articles").get("page"));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void rollbackPreservesExistingCaches() {
        ConcurrentMapCacheManager caches = new ConcurrentMapCacheManager("tags");
        TagCacheInvalidator invalidator = new TagCacheInvalidator();
        ReflectionTestUtils.setField(invalidator, "cacheManager", caches);
        caches.getCache("tags").put("tag", "old");
        TransactionSynchronizationManager.initSynchronization();
        try {
            invalidator.invalidateAfterCommit(false);
            for (TransactionSynchronization callback : TransactionSynchronizationManager.getSynchronizations()) {
                callback.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            assertEquals("old", caches.getCache("tags").get("tag").get());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
