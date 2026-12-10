package com.zou.blog.service.support;

import java.util.concurrent.atomic.AtomicLong;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** A reader that started before an unpublish can only populate the old cache generation. */
public final class ArticleCacheRevision {
    private static final AtomicLong REVISION = new AtomicLong();

    private ArticleCacheRevision() {}

    public static long current() {
        return REVISION.get();
    }

    public static void afterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            REVISION.incrementAndGet();
                        }
                    });
        } else {
            REVISION.incrementAndGet();
        }
    }
}
