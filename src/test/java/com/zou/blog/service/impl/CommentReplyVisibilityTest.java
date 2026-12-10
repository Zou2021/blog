package com.zou.blog.service.impl;

import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.util.CommentAuditStatusCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Collections;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CommentReplyVisibilityTest {
    private CommentsMapper mapper;
    private CommentServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(CommentsMapper.class);
        service = new CommentServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service, "imageUsage", org.mockito.Mockito.mock(com.zou.blog.service.image.ImageUsageIndex.class));
        ReflectionTestUtils.setField(service, "commentsMapper", mapper);
    }

    @Test
    void hidesRepliesWhoseAncestorWasRejected() {
        when(mapper.selectById(2)).thenReturn(comment(2, 1, 7, CommentAuditStatus.APPROVED));
        when(mapper.selectById(1)).thenReturn(comment(1, -1, 7, CommentAuditStatus.REJECTED));
        assertTrue(service.getReplyTreeByParentId(2).isEmpty());
        verify(mapper, never()).selectVisibleReplyTree(anyInt(), anyList());
    }

    @Test
    void refusesCrossArticleAncestorsAndCycles() {
        when(mapper.selectById(2)).thenReturn(comment(2, 1, 7, CommentAuditStatus.APPROVED));
        when(mapper.selectById(1)).thenReturn(comment(1, -1, 8, CommentAuditStatus.APPROVED));
        assertTrue(service.getReplyTreeByParentId(2).isEmpty());
        when(mapper.selectById(1)).thenReturn(comment(1, 2, 7, CommentAuditStatus.APPROVED));
        assertTrue(service.getReplyTreeByParentId(2).isEmpty());
        verify(mapper, never()).selectVisibleReplyTree(anyInt(), anyList());
    }

    @Test
    void returnsVisibleReplyTrees() {
        when(mapper.selectById(1)).thenReturn(comment(1, -1, 7, CommentAuditStatus.APPROVED));
        Comments reply = comment(2, 1, 7, CommentAuditStatus.APPROVED);
        when(mapper.selectVisibleReplyTree(eq(1), anyList())).thenReturn(Collections.singletonList(reply));
        assertEquals(2, service.getReplyTreeByParentId(1).get(0).getId());
    }

    private Comments comment(int id, int parent, int blogId, CommentAuditStatus status) {
        Comments comment = new Comments();
        comment.setId(id);
        comment.setBlogId(blogId);
        comment.setParentId(parent);
        comment.setContent("approved reply");
        comment.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(status));
        comment.setIp(CommentAuditStatusCodec.encode("127.0.0.1", status, null));
        return comment;
    }
}
