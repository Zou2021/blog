package com.zou.blog.service.impl;

import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.mapper.generator.ArticleCategoryMapper;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.mapper.generator.ArticleTagMapper;
import com.zou.blog.service.support.CommentCacheInvalidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ArticleCommentCacheInvalidationTest {
    private final ConcurrentMapCacheManager caches = new ConcurrentMapCacheManager("articles", "comments");
    private final CommentsMapper comments = mock(CommentsMapper.class);
    private final ArticleServiceImpl service = new ArticleServiceImpl();

    ArticleCommentCacheInvalidationTest() {
        CommentCacheInvalidator invalidator = new CommentCacheInvalidator();
        ReflectionTestUtils.setField(invalidator, "cacheManager", caches);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "imageUsage", org.mockito.Mockito.mock(com.zou.blog.service.image.ImageUsageIndex.class));
        ReflectionTestUtils.setField(service, "commentCacheInvalidator", invalidator);
        ReflectionTestUtils.setField(service, "articleMapper", mock(ArticleMapper.class));
        ReflectionTestUtils.setField(service, "articleTagMapper", mock(ArticleTagMapper.class));
        ReflectionTestUtils.setField(service, "articleCategoryMapper", mock(ArticleCategoryMapper.class));
        ReflectionTestUtils.setField(service, "commentsMapper", comments);
        caches.getCache("comments").put("fragment:42", "deleted comment text");
        caches.getCache("comments").put("reply_tree:7", "deleted reply text");
        caches.getCache("articles").put("article:42", "article text");
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void deleteInvalidatesFragmentsAndReplyTreeOnlyAfterCommit() throws Exception {
        TransactionSynchronizationManager.initSynchronization();
        service.remove(42);
        assertNotNull(caches.getCache("comments").get("fragment:42"));
        for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCommit();
        }
        assertNull(caches.getCache("comments").get("fragment:42"));
        assertNull(caches.getCache("comments").get("reply_tree:7"));
        assertNull(caches.getCache("articles").get("article:42"));
    }

    @Test
    void failedDeleteDoesNotInvalidateStillValidCommentData() {
        TransactionSynchronizationManager.initSynchronization();
        when(comments.delete(any())).thenThrow(new IllegalStateException("database unavailable"));
        assertThrows(IllegalStateException.class, () -> service.remove(42));
        assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty());
        assertNotNull(caches.getCache("comments").get("fragment:42"));
    }
}
