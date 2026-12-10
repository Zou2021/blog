package com.zou.blog.service.impl;

import com.zou.blog.config.AiCommentProperties;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.zou.blog.service.AiCommentService;
import java.util.Date;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.util.CommentAuditStatusCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiCommentTaskServiceImplTest {

    private static final int PAGE_SIZE = 500;

    @Mock
    private CommentsMapper commentsMapper;

    private CapturingAiCommentTaskService service;

    @BeforeEach
    void setUp() {
        service = new CapturingAiCommentTaskService();
        ReflectionTestUtils.setField(service, "commentsMapper", commentsMapper);
        ReflectionTestUtils.setField(service, "aiCommentProperties", new AiCommentProperties());
    }

    @Test
    void pendingTaskBehindFullPageOfRejectedCommentsIsStillProcessed() {
        List<Comments> rejectedPage = comments(
                1,
                PAGE_SIZE,
                CommentAuditStatus.REJECTED);
        Comments pending = comment(PAGE_SIZE + 1, CommentAuditStatus.PENDING);
        when(commentsMapper.selectAuditTaskCandidates(
                anyCollection(), isNull(), eq(PAGE_SIZE)))
                .thenReturn(rejectedPage);
        when(commentsMapper.selectAuditTaskCandidates(
                anyCollection(), eq(PAGE_SIZE), eq(PAGE_SIZE)))
                .thenReturn(Collections.singletonList(pending));

        service.processPendingComments();

        assertEquals(Collections.singletonList(PAGE_SIZE + 1), service.submittedIds);
        InOrder calls = inOrder(commentsMapper);
        calls.verify(commentsMapper).selectAuditTaskCandidates(
                anyCollection(), isNull(), eq(PAGE_SIZE));
        calls.verify(commentsMapper).selectAuditTaskCandidates(
                anyCollection(), eq(PAGE_SIZE), eq(PAGE_SIZE));
    }

    @Test
    void failedCountIncludesMatchesAfterFirstFiveHundredRecords() {
        List<Comments> firstPage = comments(
                1,
                PAGE_SIZE,
                CommentAuditStatus.AUDIT_FAILED);
        Comments lastFailure = comment(
                PAGE_SIZE + 1,
                CommentAuditStatus.AI_REPLY_FAILED);
        when(commentsMapper.selectAuditTaskCandidates(
                anyCollection(), isNull(), eq(PAGE_SIZE)))
                .thenReturn(firstPage);
        when(commentsMapper.selectAuditTaskCandidates(
                anyCollection(), eq(PAGE_SIZE), eq(PAGE_SIZE)))
                .thenReturn(Collections.singletonList(lastFailure));

        assertEquals(PAGE_SIZE + 1L, service.getFailedCount());
    }

    @Test
    void gaveUpFailuresAreHandedOffOnceAndNeverRediscovered() {
        // 2026-09-25 日志：同一条转人工的失败评论每 30 分钟被重新发现一次，每天 40 轮 × 5 行日志
        AiCommentService aiCommentService = mock(AiCommentService.class);
        ReflectionTestUtils.setField(service, "aiCommentService", aiCommentService);
        Comments permanent = comment(7, CommentAuditStatus.AUDIT_FAILED);
        permanent.setIp(CommentAuditStatusCodec.encode(
                "127.0.0.1", CommentAuditStatus.AUDIT_FAILED, "ZXFHQ_IMAGE_TOO_LARGE: 图片超限"));
        permanent.setCreateTime(new Date());
        when(commentsMapper.selectAuditTaskCandidates(anyCollection(), isNull(), eq(PAGE_SIZE)))
                .thenReturn(Collections.singletonList(permanent));

        service.reprocessFailedComments();

        verify(aiCommentService).notifyBloggerAiGaveUp(eq(7), contains("重试无效"));
        ArgumentCaptor<UpdateWrapper<Comments>> update = ArgumentCaptor.forClass(UpdateWrapper.class);
        verify(commentsMapper).update(isNull(), update.capture());
        String markedIp = update.getValue().getSqlSet();
        assertTrue(markedIp.contains("ip="), markedIp);
        assertTrue(service.submittedIds.isEmpty(), "重试无意义的评论不该再排队");

        // 标记落库后，下一轮既不计入失败数，也不再通知
        Comments handedOff = comment(7, CommentAuditStatus.AUDIT_FAILED);
        handedOff.setIp(CommentAuditStatusCodec.markHandedOff(permanent.getIp(), CommentAuditStatus.AUDIT_FAILED));
        handedOff.setCreateTime(permanent.getCreateTime());
        when(commentsMapper.selectAuditTaskCandidates(anyCollection(), isNull(), eq(PAGE_SIZE)))
                .thenReturn(Collections.singletonList(handedOff));

        assertEquals(0L, service.getFailedCount());
        service.reprocessFailedComments();
        verify(aiCommentService, times(1)).notifyBloggerAiGaveUp(anyInt(), anyString());
        verify(commentsMapper, times(1)).update(isNull(), any());

        // 标记不改状态码，后台与前台的展示分支不受影响；原 IP 与原因都还在
        assertEquals(CommentAuditStatus.AUDIT_FAILED,
                CommentAuditStatusCodec.decode(handedOff.getIp(), handedOff.getIsVisible()));
        assertEquals("[已转人工] ZXFHQ_IMAGE_TOO_LARGE: 图片超限",
                CommentAuditStatusCodec.extractReason(handedOff.getIp()));
        assertTrue(handedOff.getIp().startsWith("127.0.0.1|"));
        assertEquals(handedOff.getIp(),
                CommentAuditStatusCodec.markHandedOff(handedOff.getIp(), CommentAuditStatus.AUDIT_FAILED),
                "重复标记应原样返回");
    }

    private List<Comments> comments(
            int firstId,
            int count,
            CommentAuditStatus status) {
        List<Comments> comments = new ArrayList<>(count);
        for (int id = firstId; id < firstId + count; id++) {
            comments.add(comment(id, status));
        }
        return comments;
    }

    private Comments comment(int id, CommentAuditStatus status) {
        Comments comment = new Comments();
        comment.setId(id);
        comment.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(status));
        comment.setIp(CommentAuditStatusCodec.encode("127.0.0.1", status, null));
        return comment;
    }

    private static class CapturingAiCommentTaskService
            extends AiCommentTaskServiceImpl {

        private List<Integer> submittedIds = Collections.emptyList();

        @Override
        public void asyncProcessComments(List<Integer> commentIds) {
            submittedIds = new ArrayList<>(commentIds);
        }
    }
}
