package com.zou.blog.task;

import com.zou.blog.util.BlogIdentity;
import com.zou.blog.email.EmailNotificationService;
import com.zou.blog.util.BlogIdentity;
import com.zou.blog.model.enums.EmailNotificationType;
import com.zou.blog.service.miniapp.MiniappAdminProperties;
import com.zou.blog.service.miniapp.MiniappFeedback;
import com.zou.blog.service.miniapp.MiniappFeedbackMessage;
import com.zou.blog.service.miniapp.RecipeAdminClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

@Component
@Slf4j
public class MiniappFeedbackMailTask {
    private static final String INBOX = "/admin/miniapp/feedback?feedbackId=";

    private final MiniappAdminProperties properties;
    private final RecipeAdminClient client;
    private final EmailNotificationService mail;

    public MiniappFeedbackMailTask(MiniappAdminProperties properties, RecipeAdminClient client,
                                  EmailNotificationService mail) {
        this.properties = properties;
        this.client = client;
        this.mail = mail;
    }

    @Scheduled(initialDelay = 30000, fixedDelay = 30000)
    public void collect() {
        String recipient = BlogIdentity.ownerEmail();
        if (!properties.isConfigured() || recipient.isEmpty()) return;
        for (MiniappFeedback feedback : client.pendingFeedbackMail()) {
            long id = feedback.getId();
            try {
                String content = escaped(feedback.getContent());
                String body = "<p>炊想收到一条新反馈。</p><blockquote>" + content
                        + "</blockquote><p><a href=\"" + HtmlUtils.htmlEscape(BlogIdentity.siteUrl()) + INBOX + id + "\">打开并回复这条反馈</a></p>";
                mail.enqueue("miniapp:feedback:" + id, EmailNotificationType.MINIAPP_NEW_FEEDBACK,
                        null, recipient, "炊想 · 新反馈 #" + id, body);
                // A lost acknowledgement can be retried with the same unique mail key.
                client.acknowledgeFeedbackMail(id);
            } catch (RuntimeException ex) {
                log.warn("反馈邮件尚未完成入队确认，将重试，feedbackId={}", id, ex);
            }
        }
        for (MiniappFeedbackMessage message : client.pendingFeedbackFollowupMail()) {
            try {
                long id = message.getFeedbackId();
                String body = "<p>用户补充了一条反馈。</p><blockquote>" + escaped(message.getContent())
                        + "</blockquote>" + (message.getImageCount() > 0 ? "<p>所附图片可在后台查看。</p>" : "")
                        + "<p><a href=\"" + HtmlUtils.htmlEscape(BlogIdentity.siteUrl()) + INBOX + id + "\">打开并回复这条反馈</a></p>";
                mail.enqueue("miniapp:feedback-followup:" + message.getId(), EmailNotificationType.MINIAPP_NEW_FEEDBACK,
                        null, recipient, "炊想 · 反馈补充 #" + id, body);
                client.acknowledgeFeedbackFollowupMail(message.getId());
            } catch (RuntimeException ex) {
                log.warn("补充反馈邮件尚未完成入队确认，将重试，messageId={}", message.getId(), ex);
            }
        }
    }

    private static String escaped(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value, "UTF-8")
                .replace("\r\n", "\n").replace('\r', '\n').replace("\n", "<br>");
    }
}
