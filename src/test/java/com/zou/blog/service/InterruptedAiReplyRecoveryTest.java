package com.zou.blog.service;

import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.util.CommentAuditStatusCodec;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InterruptedAiReplyRecoveryTest {
    @Test
    void startupFindsOldReplyBehindFullPageOfOtherStatusesAndTruncatesDatePrecision() {
        CommentsMapper mapper = mock(CommentsMapper.class);
        CommentService comments = mock(CommentService.class);
        InterruptedAiReplyRecovery recovery = new InterruptedAiReplyRecovery(mapper, comments, 100_999L);
        Date cutoff = new Date(100_000L);
        List<Comments> firstPage = new ArrayList<>();
        for (int id = 1; id <= 500; id++) firstPage.add(comment(id, CommentAuditStatus.APPROVED));
        when(mapper.selectInterruptedAiReplyCandidates(eq(cutoff), isNull(), eq(500))).thenReturn(firstPage);
        when(mapper.selectInterruptedAiReplyCandidates(eq(cutoff), eq(500), eq(500)))
                .thenReturn(Collections.singletonList(comment(501, CommentAuditStatus.AI_REPLYING)));
        when(comments.recoverInterruptedAiReply(501, cutoff)).thenReturn(true);
        assertEquals(1, recovery.recover());
        verify(comments).recoverInterruptedAiReply(501, cutoff);
        verifyNoMoreInteractions(comments);
    }

    @Test
    void startupDoesNotFailWebsiteWhenRecoveryDatabaseReadFails() {
        CommentsMapper mapper = mock(CommentsMapper.class);
        CommentService comments = mock(CommentService.class);
        when(mapper.selectInterruptedAiReplyCandidates(any(), isNull(), eq(500)))
                .thenThrow(new IllegalStateException("temporary database failure"));
        assertDoesNotThrow(() -> new InterruptedAiReplyRecovery(mapper, comments, 100_999L).run(null));
        verifyNoInteractions(comments);
    }

    private Comments comment(int id, CommentAuditStatus status) {
        Comments comment = new Comments();
        comment.setId(id);
        comment.setIp(CommentAuditStatusCodec.encode("127.0.0.1", status, null));
        comment.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(status));
        return comment;
    }
}
