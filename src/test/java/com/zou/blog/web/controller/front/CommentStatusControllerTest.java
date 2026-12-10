package com.zou.blog.web.controller.front;

import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.CommentService;
import com.zou.blog.util.CommentAuditStatusCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CommentStatusControllerTest {

    private static final String FRONTEND_MESSAGE =
            "当前AI服务暂时不可用，请稍后再试。";
    private static final String DIAGNOSTIC_REASON =
            "文字留言审核失败 [COMMENT_AI_HTTP_429]：quota exhausted；模型=deepseek-v4-flash";

    @Mock
    private CommentsMapper commentsMapper;

    @Mock
    private CommentService commentService;

    private CommentStatusController controller;

    @BeforeEach
    void setUp() {
        controller = new CommentStatusController();
        AiCommentProperties properties = new AiCommentProperties();
        properties.setReplyEnabled(true);
        ReflectionTestUtils.setField(controller, "commentsMapper", commentsMapper);
        ReflectionTestUtils.setField(controller, "commentService", commentService);
        ReflectionTestUtils.setField(controller, "aiCommentProperties", properties);
    }

    @Test
    void auditFailureKeepsDiagnosticReasonStoredButReturnsOnlyGenericMessage() {
        Comments comment = failedComment(101, CommentAuditStatus.AUDIT_FAILED);
        when(commentsMapper.selectById(101)).thenReturn(comment);

        CommentStatusController.CommentDetailVO result =
                controller.getCommentDetail(101);

        assertEquals(FRONTEND_MESSAGE, result.getRejectReason());
        assertFalse(result.getRejectReason().contains("429"));
        assertEquals(DIAGNOSTIC_REASON,
                CommentAuditStatusCodec.extractReason(comment.getIp()));
    }

    @Test
    void aiReplyFailureKeepsDiagnosticReasonStoredButReturnsOnlyGenericMessage() {
        Comments comment = failedComment(102, CommentAuditStatus.AI_REPLY_FAILED);
        when(commentsMapper.selectById(102)).thenReturn(comment);
        when(commentsMapper.selectList(any())).thenReturn(Collections.emptyList());

        CommentStatusController.CommentDetailVO result =
                controller.getCommentDetail(102);

        assertEquals(FRONTEND_MESSAGE, result.getRejectReason());
        assertFalse(result.getRejectReason().contains("deepseek"));
        assertEquals(DIAGNOSTIC_REASON,
                CommentAuditStatusCodec.extractReason(comment.getIp()));
    }

    @Test
    void policyRejectionStillReturnsItsModerationReason() {
        String policyReason = "评论包含敏感内容";
        Comments comment = failedComment(
                103, CommentAuditStatus.REJECTED, policyReason);
        when(commentsMapper.selectById(103)).thenReturn(comment);

        CommentStatusController.CommentDetailVO result =
                controller.getCommentDetail(103);

        assertEquals(policyReason, result.getRejectReason());
    }

    @Test
    void spoofedOwnerEmailDoesNotSuppressAiReplyAndSpoofedAiNicknameIsNotAnAiReply() {
        Comments comment = failedComment(104, CommentAuditStatus.APPROVED);
        comment.setEmail("owner@example.invalid");
        Comments reply = failedComment(105, CommentAuditStatus.APPROVED);
        reply.setNickname("AI小助手");
        reply.setEmail("owner@example.invalid");
        when(commentsMapper.selectById(104)).thenReturn(comment);
        when(commentsMapper.selectList(any())).thenReturn(Collections.singletonList(reply));
        CommentStatusController.CommentDetailVO result = controller.getCommentDetail(104);
        assertTrue(result.getNeedAiReply());
        assertNull(result.getAiReply());
    }

    @Test
    void persistedAiOriginIsReturnedForAiRepliedVisibility() {
        Comments comment = failedComment(106, CommentAuditStatus.APPROVED);
        Comments reply = failedComment(107, CommentAuditStatus.AI_REPLIED);
        reply.setIp(CommentAuditStatusCodec.encode("ai:127.0.0.1", CommentAuditStatus.AI_REPLIED, null));
        when(commentsMapper.selectById(106)).thenReturn(comment);
        when(commentsMapper.selectList(any())).thenReturn(Collections.singletonList(reply));
        CommentStatusController.CommentDetailVO result = controller.getCommentDetail(106);
        assertNotNull(result.getAiReply());
        assertEquals(107, result.getAiReply().getId());
        assertFalse(result.getNeedAiReply());
    }

    @Test
    void repliesBetweenReadersDoNotTellTheBrowserToWaitForAnAssistant() {
        Comments child=failedComment(109,CommentAuditStatus.APPROVED);child.setParentId(110);child.setEmail("a@example.com");child.setContent("下次一起去玩");
        Comments parent=failedComment(110,CommentAuditStatus.APPROVED);parent.setEmail("b@example.com");parent.setIp("guest:1");
        when(commentsMapper.selectById(109)).thenReturn(child);when(commentsMapper.selectById(110)).thenReturn(parent);
        when(commentsMapper.selectList(any())).thenReturn(Collections.emptyList());
        assertFalse(controller.getCommentDetail(109).getNeedAiReply());
    }

    @Test
    void allTopLevelOwnerCommentsKeepPollingUntilTheirRequiredReplyFinishes() {
        for (String text : new String[]{"主播主播，可以生成一张在农村、夕阳和猫的照片吗？", "谢谢大家的留言"}) {
            Comments comment = failedComment(108, CommentAuditStatus.AI_REPLYING);
            comment.setIp(CommentAuditStatusCodec.encode("owner:127.0.0.1", CommentAuditStatus.AI_REPLYING, null));
            comment.setContent(text);
            when(commentsMapper.selectById(108)).thenReturn(comment);
            when(commentsMapper.selectList(any())).thenReturn(Collections.emptyList());
            CommentStatusController.CommentDetailVO result = controller.getCommentDetail(108);
            assertTrue(result.getNeedAiReply());
            assertEquals(2, result.getStatus());
        }
    }

    private Comments failedComment(Integer id, CommentAuditStatus status) {
        return failedComment(id, status, DIAGNOSTIC_REASON);
    }

    private Comments failedComment(
            Integer id,
            CommentAuditStatus status,
            String reason) {
        Comments comment = new Comments();
        comment.setId(id);
        comment.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(status));
        comment.setIp(CommentAuditStatusCodec.encode("127.0.0.1", status, reason));
        comment.setParentId(-1);
        return comment;
    }
}
