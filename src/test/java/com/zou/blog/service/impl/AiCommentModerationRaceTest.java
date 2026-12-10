package com.zou.blog.service.impl;

import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.email.EmailService;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.CommentService;
import com.zou.blog.util.CommentAuditStatusCodec;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AiCommentModerationRaceTest {
    private final CommentsMapper mapper = mock(CommentsMapper.class);
    private final CommentService comments = mock(CommentService.class);
    private final EmailService emails = mock(EmailService.class);
    private final ArticleMapper articles = mock(ArticleMapper.class);
    private final AiCommentProperties properties = new AiCommentProperties();
    private final AiCommentServiceImpl service = spy(new AiCommentServiceImpl());
    private final Comments comment = new Comments();

    AiCommentModerationRaceTest() {
        comment.setId(7);
        comment.setBlogId(42);
        comment.setParentId(-1);
        comment.setEmail("reader@example.com");
        comment.setNickname("reader");
        comment.setContent("hello");
        comment.setIp(CommentAuditStatusCodec.encode("127.0.0.1", CommentAuditStatus.AI_REPLY_FAILED, null));
        comment.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(CommentAuditStatus.AI_REPLY_FAILED));
        when(mapper.selectById(7)).thenReturn(comment);
        ReflectionTestUtils.setField(service, "commentsMapper", mapper);
        ReflectionTestUtils.setField(service, "commentService", comments);
        ReflectionTestUtils.setField(service, "emailService", emails);
        ReflectionTestUtils.setField(service, "articleMapper", articles);
        ReflectionTestUtils.setField(service, "aiCommentProperties", properties);
        properties.setReplyEnabled(true);
        when(comments.transitionAuditStatus(7, CommentAuditStatus.AI_REPLYING, null,
                CommentAuditStatus.AI_REPLY_FAILED)).thenReturn(true);
    }

    @Test
    void failedGenerationDoesNotNotifyAfterHumanStateChange() {
        doReturn(AiReplyResult.fail("provider unavailable")).when(service).generateReply(comment);
        assertTrue(service.processComment(7));
        verify(comments).transitionAuditStatus(7, CommentAuditStatus.AI_REPLY_FAILED,
                "provider unavailable", CommentAuditStatus.AI_REPLYING);
        verifyNoInteractions(emails, articles);
    }

    @Test
    void failedSaveDoesNotNotifyAfterHumanStateChange() {
        doReturn(AiReplyResult.success("测试回复", "test", 1.0)).when(service).generateReply(comment);
        when(comments.completeAiReply(eq(7), any())).thenThrow(new IllegalStateException("already deleted"));
        assertTrue(service.processComment(7));
        verify(comments).completeAiReply(eq(7), any());
        verifyNoInteractions(emails);
    }

    @Test
    void unchangedCommentStillGetsFallbackAfterGenerationFailure() {
        doReturn(AiReplyResult.fail("provider unavailable")).when(service).generateReply(comment);
        when(comments.transitionAuditStatus(7, CommentAuditStatus.AI_REPLY_FAILED,
                "provider unavailable", CommentAuditStatus.AI_REPLYING)).thenReturn(true);
        Article article = new Article();
        article.setId(42);
        article.setArticleTitle("test");
        article.setArticleUrl("test");
        when(articles.selectById(42)).thenReturn(article);
        assertTrue(service.processComment(7));
        verify(emails).sendHtmlEmail(anyString(), any(), eq(7), eq("reader@example.com"), anyString(), anyString());
    }

    @Test
    void disabledReplyRetryDoesNotNotifyWhenApprovalTransitionLosesRace() {
        properties.setReplyEnabled(false);
        comment.setParentId(8);comment.setContent("AI帮忙解答");Comments parent=new Comments();parent.setId(8);parent.setIp("guest:127.0.0.2");parent.setEmail("other@example.com");when(mapper.selectById(8)).thenReturn(parent);
        assertTrue(service.processComment(7));
        verifyNoInteractions(emails, articles);
    }
}
