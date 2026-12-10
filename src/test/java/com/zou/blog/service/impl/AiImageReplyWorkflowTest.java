package com.zou.blog.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.email.EmailService;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiCommentAuditResult;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.CommentService;
import com.zou.blog.service.impl.aicomment.*;
import com.zou.blog.util.CommentAuditStatusCodec;
import com.zou.blog.util.CommentOrigin;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AiImageReplyWorkflowTest {
    final CommentsMapper mapper = mock(CommentsMapper.class);
    final CommentService comments = mock(CommentService.class, invocation -> {
        if ("transitionAuditStatus".equals(invocation.getMethod().getName())) return true;
        return org.mockito.Answers.RETURNS_DEFAULTS.answer(invocation);
    });
    final ArticleMapper articles = mock(ArticleMapper.class);
    final EmailService emails = mock(EmailService.class);
    final AiCommentProperties properties = new AiCommentProperties();
    final Comments comment = new Comments();

    AiImageReplyWorkflowTest() {
        comment.setId(7);comment.setBlogId(1);comment.setParentId(-1);
        comment.setNickname("读者");comment.setEmail("reader@example.com");
        comment.setContent("主播主播，可以生成一张在农村、夕阳和猫的照片吗？");
        comment.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(CommentAuditStatus.PENDING));
        comment.setIp(CommentAuditStatusCodec.encode("127.0.0.1",CommentAuditStatus.PENDING,null));
        when(mapper.selectById(7)).thenReturn(comment);
        Article article = new Article();article.setId(1);article.setArticleTitle("留言板");article.setArticleUrl("links");
        when(articles.selectById(1)).thenReturn(article);
        when(comments.findThreadId(anyInt())).thenReturn(7);
    }

    @Test
    void aPolicyRejectionHidesTheCommentAndNeverPublishesOrNotifies() {
        assertTrue(workflow(c->AiReplyResult.reject("涉及政治内容的图片请求不予生成。")).processComment(7));
        verify(comments).transitionAuditStatus(7,CommentAuditStatus.REJECTED,
                "涉及政治内容的图片请求不予生成。",CommentAuditStatus.AI_REPLYING);
        verify(comments,never()).completeAiReply(anyInt(),any());
        verifyNoInteractions(emails,articles);
    }

    @Test
    void successfulImagesAreSavedBeforeRelatedNotifications() {
        when(comments.completeAiReply(eq(7),any())).thenAnswer(i->{((Comments)i.getArgument(1)).setId(8);return true;});
        assertTrue(workflow(c->AiReplyResult.success("<img src=\"https://media.example.com/img/cat.jpg\">","gpt-image-2-codex",1)).processComment(7));
        org.mockito.InOrder order=inOrder(comments,emails);
        order.verify(comments).completeAiReply(eq(7),any());
        order.verify(emails).sendInteractionEmail(anyString(),any(),any());
        order.verify(emails).sendHtmlEmail(anyString(),any(),eq(7),eq("reader@example.com"),anyString(),anyString());
    }

    @Test
    void anOutageIsRetryableAndDoesNotPretendToBeAContentRejection() {
        assertTrue(workflow(c->AiReplyResult.fail("图片生成失败，请稍后重试")).processComment(7));
        verify(comments).transitionAuditStatus(7,CommentAuditStatus.AI_REPLY_FAILED,
                "图片生成失败，请稍后重试",CommentAuditStatus.AI_REPLYING);
        verify(emails,never()).sendInteractionEmail(anyString(),any(),any());
        verify(comments,never()).completeAiReply(anyInt(),any());
    }

    @Test
    void readersCanConverseWithoutAnAssistantReplyOrRetryLoop() {
        Comments parent=new Comments();parent.setId(6);parent.setParentId(-1);parent.setEmail("another@example.com");parent.setIp("guest:1");
        parent.setContent("这个周末出去玩");when(mapper.selectById(6)).thenReturn(parent);
        comment.setParentId(6);comment.setContent("好呀，下次一起去");
        AtomicBoolean called=new AtomicBoolean();
        assertTrue(workflow(c->{called.set(true);return AiReplyResult.fail("should not call");}).processComment(7));
        assertFalse(called.get());verify(comments,never()).completeAiReply(anyInt(),any());
        verify(comments,never()).transitionAuditStatus(eq(7),eq(CommentAuditStatus.AI_REPLYING),any(),any());
    }

    @Test
    void anExplicitOwnerImageRequestIsNotSilentlySkipped() {
        comment.setIp(CommentAuditStatusCodec.encode("owner:1",CommentAuditStatus.PENDING,null));
        assertEquals(CommentOrigin.ROLE_OWNER,CommentOrigin.role(comment.getIp(),comment.getAvatar()));
        AtomicBoolean called=new AtomicBoolean();
        assertTrue(workflow(c->{called.set(true);return AiReplyResult.fail("temporarily unavailable");}).processComment(7));
        assertTrue(called.get());
    }

    @Test void aPeerImageRequestIsRoutedBeforeTheOrdinaryConversationSkipRule(){
        Comments parent=new Comments();parent.setId(6);parent.setIp("guest:2");parent.setEmail("another@example.com");when(mapper.selectById(6)).thenReturn(parent);
        comment.setParentId(6);comment.setContent("把左边那块换绿，其他不动");assertFalse(CommentReplyPolicy.shouldReply(comment,parent));
        when(comments.completeAiReply(eq(7),any())).thenAnswer(call->{((Comments)call.getArgument(1)).setId(8);return true;});
        AiCommentWorkflow routed=new AiCommentWorkflow(properties,mapper,comments,new AiCommentNotifier(articles,mapper,comments,emails),new AiCommentDiagnostics(properties,new ObjectMapper()),
                c->AiCommentAuditResult.success(1),c->{fail("A successful image request must not run text reply");return null;},c->AiReplyResult.success("<img src=\"https://media.example.com/img/edited.png\">","gpt-image-2.5-sunburst",1));
        assertTrue(routed.processComment(7));verify(comments).completeAiReply(eq(7),any());
    }

    @Test void semanticNonImagePeerConversationDoesNotMakeTheAssistantInterrupt(){
        Comments parent=new Comments();parent.setId(6);parent.setIp("guest:2");parent.setEmail("another@example.com");when(mapper.selectById(6)).thenReturn(parent);
        comment.setParentId(6);comment.setContent("周末一起出去玩吧");assertFalse(CommentReplyPolicy.shouldReply(comment,parent));
        AiCommentWorkflow routed=new AiCommentWorkflow(properties,mapper,comments,new AiCommentNotifier(articles,mapper,comments,emails),new AiCommentDiagnostics(properties,new ObjectMapper()),
                c->AiCommentAuditResult.success(1),c->{fail("Ordinary peer chat must not get an assistant response");return null;},c->null);
        assertTrue(routed.processComment(7));verify(comments,never()).completeAiReply(anyInt(),any());verify(comments).transitionAuditStatus(7,CommentAuditStatus.APPROVED,null,CommentAuditStatus.AI_REPLYING);
    }

    AiCommentWorkflow workflow(Function<Comments,AiReplyResult> reply) {
        return new AiCommentWorkflow(properties,mapper,comments,
                new AiCommentNotifier(articles,mapper,comments,emails),
                new AiCommentDiagnostics(properties,new ObjectMapper()),
                c->AiCommentAuditResult.success(1),reply);
    }
}
