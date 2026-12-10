package com.zou.blog.email;

import com.zou.blog.email.model.EmailDto;
import com.zou.blog.model.enums.EmailNotificationType;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import com.zou.blog.util.TextUtils;

/**
 * 邮件服务。
 *
 * @author 14470
 */
@Service
public class EmailServiceImpl implements EmailService {

    @Resource
    private EmailNotificationService emailNotificationService;

    /**
     * 创建评论或留言互动提醒任务。
     *
     * @param idempotencyKey 业务幂等键
     * @param type 通知类型
     * @param email 邮件业务内容
     */
    @Override
    public void sendInteractionEmail(String idempotencyKey,
                                     EmailNotificationType type,
                                     EmailDto email) {
        String user = TextUtils.isBlank(email.getUserTo())
                ? email.getEmailTo()
                : email.getUserTo();
        String subject = type == EmailNotificationType.BLOGGER_NEW_COMMENT
                ? "博客收到一条新留言 - Mayday博客"
                : "您的评论收到新回复 - Mayday博客";
        String htmlContent = type == EmailNotificationType.BLOGGER_NEW_COMMENT
                ? BlogEmailTemplateRenderer.renderNewComment(
                        user, email.getBlogTitle(), email.getContent(), email.getUrl())
                : BlogEmailTemplateRenderer.renderNotification(
                        user, email.getBlogTitle(), email.getContent(), email.getUrl());
        sendHtmlEmail(
                idempotencyKey,
                type,
                email.getCommentId(),
                email.getEmailTo(),
                subject,
                htmlContent);
    }

    @Override
    public void sendHtmlEmail(String idempotencyKey,
                              EmailNotificationType type,
                              Integer commentId,
                              String recipient,
                              String subject,
                              String htmlContent) {
        emailNotificationService.enqueue(
                idempotencyKey,
                type,
                commentId,
                recipient,
                subject,
                htmlContent);
    }

}
