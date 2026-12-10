package com.zou.blog.service.impl.aicomment;

import com.zou.blog.util.BlogIdentity;
import com.zou.blog.email.BlogEmailTemplateRenderer;
import com.zou.blog.email.EmailService;
import com.zou.blog.email.model.EmailDto;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.EmailNotificationType;
import com.zou.blog.service.CommentService;
import lombok.extern.slf4j.Slf4j;

import static com.zou.blog.service.impl.aicomment.AiCommentContent.convertEmojisToHtml;

/**
 * 评论审核 / AI 回复流程里的邮件：博主新留言提醒、父评论被回复提醒、给留言者的结果通知（回复成功的合并邮件或审核通过兜底）、
 * AI 审核失败时提醒博主人工处理。发信失败只记日志，不影响主流程。
 * 2026-10-09 从 AiCommentServiceImpl 拆出（邮件内容与去重 key 未改；三处拼评论链接合成 buildCommentUrl 一份）。
 */
@Slf4j
public final class AiCommentNotifier {

    /** 博主固定邮箱 */

    private final ArticleMapper articleMapper;
    private final CommentsMapper commentsMapper;
    private final CommentService commentService;
    private final EmailService emailService;

    public AiCommentNotifier(
            ArticleMapper articleMapper,
            CommentsMapper commentsMapper,
            CommentService commentService,
            EmailService emailService) {
        this.articleMapper = articleMapper;
        this.commentsMapper = commentsMapper;
        this.commentService = commentService;
        this.emailService = emailService;
    }

    /**
     * AI回复成功后给留言者发送唯一一封合并通知。
     */
    public void sendApprovedAndReplied(Comments originalComment,
                                       Comments aiReply,
                                       String replyContent) {
        try {
            Article article = articleMapper.selectById(originalComment.getBlogId());
            if (article == null) {
                log.warn("无法获取文章信息，跳过邮件发送: blogId={}", originalComment.getBlogId());
                return;
            }

            String pageUrl = buildCommentUrl(article, aiReply.getId());
            String emailContent = BlogEmailTemplateRenderer.renderApprovedAndReplied(
                    originalComment.getNickname(),
                    article.getArticleTitle(),
                    normalizeEmailContent(originalComment.getContent()),
                    convertEmojisToHtml(replyContent),
                    pageUrl);
            emailService.sendHtmlEmail(
                    submitterOutcomeKey(originalComment.getId()),
                    EmailNotificationType.COMMENT_APPROVED_AND_REPLIED,
                    originalComment.getId(),
                    originalComment.getEmail(),
                    "您的评论已通过审核并收到回复 - Mayday博客",
                    emailContent);
            log.info("审核通过并已回复通知已创建: to={}, commentId={}",
                    originalComment.getEmail(),
                    originalComment.getId());
        } catch (Exception e) {
            log.error("创建审核通过并已回复通知失败: commentId={}",
                    originalComment.getId(),
                    e);
        }
    }

    /**
     * 发送邮件通知博主（当有人给博主留言且审核通过时）
     */
    public void sendToBlogger(Comments comment) {
        try {
            // 获取文章信息
            Article article = articleMapper.selectById(comment.getBlogId());
            if (article == null) {
                log.warn("无法获取文章信息，跳过邮件发送: blogId={}", comment.getBlogId());
                return;
            }

            // 构建邮件DTO
            EmailDto emailDto = new EmailDto();
            emailDto.setBlogTitle(article.getArticleTitle());
            emailDto.setEmailTo(BlogIdentity.ownerEmail());
            emailDto.setContent(comment.getContent());
            emailDto.setUserTo("博主");
            emailDto.setCommentId(comment.getId());
            emailDto.setUrl(buildCommentUrl(article, comment.getId()));

            emailService.sendInteractionEmail(
                    "comment:" + comment.getId() + ":blogger",
                    EmailNotificationType.BLOGGER_NEW_COMMENT,
                    emailDto);
            log.info("博主留言通知已创建: commentId={}, from={}",
                    comment.getId(),
                    comment.getNickname());
        } catch (Exception e) {
            log.error("发送博主留言通知邮件失败: commentId={}", comment.getId(), e);
            // 邮件发送失败不影响主流程
        }
    }

    /**
     * 发送邮件通知给父评论作者（当有人回复其评论且审核通过时）
     */
    public void sendToParentAuthor(Comments comment) {
        try {
            // 获取父评论信息
            Comments parentComment = commentsMapper.selectById(comment.getParentId());
            if (parentComment == null) {
                log.warn("无法获取父评论信息，跳过邮件发送: parentId={}", comment.getParentId());
                return;
            }
            if (sameEmail(comment.getEmail(), parentComment.getEmail())) {
                log.info("评论者回复自己，不发送父评论提醒: commentId={}, parentId={}",
                        comment.getId(),
                        comment.getParentId());
                return;
            }

            // 获取文章信息
            Article article = articleMapper.selectById(comment.getBlogId());
            if (article == null) {
                log.warn("无法获取文章信息，跳过邮件发送: blogId={}", comment.getBlogId());
                return;
            }

            // 构建邮件DTO
            EmailDto emailDto = new EmailDto();
            emailDto.setBlogTitle(article.getArticleTitle());
            emailDto.setEmailTo(parentComment.getEmail());
            emailDto.setContent(comment.getContent());
            emailDto.setUserTo(parentComment.getNickname());
            emailDto.setCommentId(comment.getId());
            emailDto.setUrl(buildCommentUrl(article, comment.getId()));

            emailService.sendInteractionEmail(
                    "comment:" + comment.getId() + ":parent:" + parentComment.getId(),
                    EmailNotificationType.PARENT_COMMENT_REPLY,
                    emailDto);
            log.info("父评论回复通知已创建: to={}, commentId={}",
                    parentComment.getEmail(),
                    comment.getId());
        } catch (Exception e) {
            log.error("发送评论回复邮件通知失败: commentId={}", comment.getId(), e);
            // 邮件发送失败不影响主流程
        }
    }

    /**
     * AI回复失败（或未启用、人工通过）时给留言者发送审核通过通知。
     */
    public void sendApprovalFallback(Comments comment) {
        try {
            Article article = articleMapper.selectById(comment.getBlogId());
            if (article == null) {
                log.warn("无法获取文章信息，跳过邮件发送: blogId={}", comment.getBlogId());
                return;
            }

            String subject = "✅ 您的评论已通过审核 - Mayday博客";
            String pageUrl = buildCommentUrl(article, comment.getId());
            String emailContent = BlogEmailTemplateRenderer.renderAuditApprovedFallback(
                    comment.getNickname(),
                    article.getArticleTitle(),
                    normalizeEmailContent(comment.getContent()),
                    pageUrl);

            emailService.sendHtmlEmail(
                    submitterOutcomeKey(comment.getId()),
                    EmailNotificationType.COMMENT_APPROVED_FALLBACK,
                    comment.getId(),
                    comment.getEmail(),
                    subject,
                    emailContent);
            log.info("审核通过兜底通知已创建: to={}, commentId={}",
                    comment.getEmail(), comment.getId());
        } catch (Exception e) {
            log.error("创建审核通过兜底通知失败: commentId={}", comment.getId(), e);
        }
    }

    /** AI 审核自身失败（重试耗尽）时提醒博主去后台人工审核。 */
    public void sendAuditFailedEmailToBlogger(Comments comment, String reason) {
        try {
            Article article = articleMapper.selectById(comment.getBlogId());
            if (article == null) {
                log.warn("无法获取文章信息，跳过人工审核提醒: blogId={}", comment.getBlogId());
                return;
            }
            emailService.sendHtmlEmail(
                    "audit-failed:" + comment.getId(),
                    EmailNotificationType.BLOGGER_AUDIT_FAILED,
                    comment.getId(),
                    BlogIdentity.ownerEmail(),
                    "⚠ 有评论待人工审核 - Mayday博客",
                    BlogEmailTemplateRenderer.renderAuditFailedForBlogger(
                            comment.getNickname(),
                            article.getArticleTitle(),
                            normalizeEmailContent(comment.getContent()),
                            reason,
                            BlogIdentity.siteUrl() + "/admin/comments"));
            log.info("人工审核提醒已创建: commentId={}, reason={}", comment.getId(), reason);
        } catch (Exception e) {
            log.error("创建人工审核提醒失败: commentId={}", comment.getId(), e);
        }
    }

    /**
     * 评论在页面上的链接：留言板（文章 1）在 /links，其它在 /post/{url}；带 commentId 和 threadId（顶级评论 ID，前端靠它展开楼层）。
     */
    private String buildCommentUrl(Article article, Integer commentId) {
        String basePath = BlogIdentity.siteUrl();
        if (article.getId().equals(1)) {
            basePath += "/links";
        } else {
            basePath += "/post/" + article.getArticleUrl();
        }
        // 添加评论定位参数
        Integer threadId = commentService.findThreadId(commentId);
        basePath += "?commentId=" + commentId;
        if (threadId != null) {
            basePath += "&threadId=" + threadId;
        }
        return basePath;
    }

    private static String submitterOutcomeKey(Integer commentId) {
        return "comment:" + commentId + ":submitter-outcome";
    }

    private static String normalizeEmailContent(String content) {
        return content == null
                ? ""
                : convertEmojisToHtml(content);
    }

    private static boolean sameEmail(String first, String second) {
        return first != null
                && second != null
                && first.trim().equalsIgnoreCase(second.trim());
    }
}
