package com.zou.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.support.CommentCacheInvalidator;
import com.zou.blog.service.CommentService;
import com.zou.blog.util.CommentAuditStatusCodec;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CommentInterruptedReplyTransitionTest {
    private final CommentsMapper mapper = mock(CommentsMapper.class);
    private final CommentCacheInvalidator cache = mock(CommentCacheInvalidator.class);
    private final CommentServiceImpl service = new CommentServiceImpl();
    private final Date cutoff = new Date(100_000L);

    CommentInterruptedReplyTransitionTest() {
        org.springframework.test.util.ReflectionTestUtils.setField(service, "imageUsage", org.mockito.Mockito.mock(com.zou.blog.service.image.ImageUsageIndex.class));
        ReflectionTestUtils.setField(service, "commentsMapper", mapper);
        ReflectionTestUtils.setField(service, "commentCacheInvalidator", cache);
        when(mapper.selectCount(any())).thenReturn(0L);
    }

    @Test
    void oldTaskUsesStatusAndTimestampCasAndPreservesExistingReason() {
        Comments old = comment(CommentAuditStatus.AI_REPLYING, 99_000L);
        old.setIp("127.0.0.1|existing note|2");
        when(mapper.selectById(7)).thenReturn(old);
        when(mapper.update(isNull(), any())).thenReturn(1);
        assertTrue(service.recoverInterruptedAiReply(7, cutoff));
        ArgumentCaptor<UpdateWrapper<Comments>> wrapper = ArgumentCaptor.forClass(UpdateWrapper.class);
        verify(mapper).update(isNull(), wrapper.capture());
        String predicate = wrapper.getValue().getSqlSegment();
        assertTrue(predicate.contains("is_visible ="));
        assertTrue(predicate.contains("ip ="));
        assertTrue(predicate.contains("update_time ="));
        assertTrue(predicate.contains("update_time <"));
        assertTrue(wrapper.getValue().getParamNameValuePairs().containsValue("127.0.0.1|existing note|5"));
        verify(cache).invalidateAfterCommit();
        verify(mapper, never()).insert(any());
    }

    @Test
    void currentProcessTaskMissingDateAndHumanRejectionAreUntouched() {
        for (Comments current : new Comments[]{comment(CommentAuditStatus.AI_REPLYING, 100_000L),
                comment(CommentAuditStatus.AI_REPLYING, 101_000L), comment(CommentAuditStatus.REJECTED, 99_000L)}) {
            when(mapper.selectById(7)).thenReturn(current);
            assertFalse(service.recoverInterruptedAiReply(7, cutoff));
        }
        Comments missingTime = comment(CommentAuditStatus.AI_REPLYING, 99_000L);
        missingTime.setUpdateTime(null);
        when(mapper.selectById(7)).thenReturn(missingTime);
        assertFalse(service.recoverInterruptedAiReply(7, cutoff));
        verify(mapper, never()).update(any(), any());
        verifyNoInteractions(cache);
    }

    @Test
    void concurrentModerationOrRestartedProcessingWinsWithoutRetryOrNotification() {
        when(mapper.selectById(7)).thenReturn(comment(CommentAuditStatus.AI_REPLYING, 99_000L));
        when(mapper.update(isNull(), any())).thenReturn(0);
        assertFalse(service.recoverInterruptedAiReply(7, cutoff));
        verify(mapper).selectById(7);
        verify(mapper).update(isNull(), any());
        verifyNoInteractions(cache);
        verify(mapper, never()).insert(any());
    }

    @Test
    void historicalTaskWithExistingAiReplyIsNeverRequeued() {
        when(mapper.selectById(7)).thenReturn(comment(CommentAuditStatus.AI_REPLYING, 99_000L));
        when(mapper.selectCount(any())).thenReturn(1L);
        assertFalse(service.recoverInterruptedAiReply(7, cutoff));
        verify(mapper, never()).update(any(), any());
        verifyNoInteractions(cache);
    }

    @Test
    void failedReplyInsertRollsBackTheStatusTransitionThroughSpringTransactionProxy() {
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        ProxyFactory factory = new ProxyFactory(service);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        CommentService transactional = (CommentService) factory.getProxy();
        when(mapper.selectById(7)).thenReturn(comment(CommentAuditStatus.AI_REPLYING, 99_000L));
        when(mapper.update(isNull(), any())).thenReturn(1);
        when(mapper.insert(any())).thenReturn(0);
        assertThrows(IllegalStateException.class, () -> transactional.completeAiReply(7, new Comments()));
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    @Test
    void alreadyCompletedReplyCannotBeInsertedAgain() {
        when(mapper.selectById(7)).thenReturn(comment(CommentAuditStatus.AI_REPLIED, 99_000L));
        assertFalse(service.completeAiReply(7, new Comments()));
        verify(mapper, never()).insert(any());
        verify(mapper, never()).update(any(), any());
    }

    private Comments comment(CommentAuditStatus status, long updateTime) {
        Comments comment = new Comments();
        comment.setId(7);
        comment.setIp(CommentAuditStatusCodec.encode("127.0.0.1", status, null));
        comment.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(status));
        comment.setUpdateTime(new Date(updateTime));
        return comment;
    }
}
