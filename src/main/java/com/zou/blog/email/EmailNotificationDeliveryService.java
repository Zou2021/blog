package com.zou.blog.email;

import com.zou.blog.mapper.custom.EmailNotificationMapper;
import com.zou.blog.model.domain.EmailNotification;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import java.util.Calendar;
import java.util.Date;

/**
 * 邮件任务实际投递器。
 */
@Slf4j
@Service
public class EmailNotificationDeliveryService {

    private static final int[] RETRY_DELAY_MINUTES = {1, 5, 15};

    @Resource
    private EmailNotificationMapper emailNotificationMapper;

    @Resource
    private JavaMailSenderImpl mailSender;

    @Resource
    private EmailInlineImageEmbedder inlineImageEmbedder;

    @Async("myThreadPool")
    public void deliverAsync(Long notificationId) {
        try {
            deliver(notificationId);
        } catch (Exception e) {
            log.error("邮件通知异步投递异常: notificationId={}", notificationId, e);
        }
    }

    public boolean deliver(Long notificationId) {
        if (notificationId == null
                || emailNotificationMapper.claimForSending(notificationId) == 0) {
            return false;
        }

        EmailNotification notification = emailNotificationMapper.selectById(notificationId);
        if (notification == null) {
            log.error("邮件通知记录不存在: notificationId={}", notificationId);
            return false;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setTo(notification.getRecipient());
            helper.setSubject(notification.getSubject());
            // 图床防盗链挡住了邮箱客户端，正文里的图改成内嵌附件随信发出。
            EmailInlineImageEmbedder.Result body =
                    inlineImageEmbedder.embed(notification.getHtmlContent());
            helper.setText(body.getHtml(), true);
            for (EmailInlineImageEmbedder.InlineImage image : body.getImages()) {
                helper.addInline(
                        image.getContentId(),
                        new ByteArrayResource(image.getBytes()),
                        image.getContentType());
            }
            helper.setFrom(new InternetAddress(
                    mailSender.getUsername(),
                    "Mayday博客"));
            mailSender.send(message);
            emailNotificationMapper.markSent(notificationId);
            log.info("邮件通知发送成功: notificationId={}, type={}, to={}",
                    notificationId,
                    notification.getNotificationType(),
                    notification.getRecipient());
            return true;
        } catch (Exception e) {
            int failedAttempts = valueOrZero(notification.getRetryCount()) + 1;
            Date nextRetryTime = nextRetryTime(
                    failedAttempts,
                    notification.getMaxRetries());
            emailNotificationMapper.markFailed(
                    notificationId,
                    truncateError(e),
                    nextRetryTime);
            log.warn("邮件通知发送失败: notificationId={}, attempt={}, nextRetryTime={}, reason={}",
                    notificationId,
                    failedAttempts,
                    nextRetryTime,
                    e.getMessage());
            return false;
        }
    }

    private Date nextRetryTime(int failedAttempts, Integer configuredMaxRetries) {
        int maxRetries = configuredMaxRetries == null
                ? RETRY_DELAY_MINUTES.length
                : configuredMaxRetries;
        if (failedAttempts > maxRetries
                || failedAttempts > RETRY_DELAY_MINUTES.length) {
            return null;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.add(
                Calendar.MINUTE,
                RETRY_DELAY_MINUTES[failedAttempts - 1]);
        return calendar.getTime();
    }

    private int valueOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    private String truncateError(Exception exception) {
        String message = exception.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = exception.getClass().getSimpleName();
        }
        return message.length() > 1000 ? message.substring(0, 1000) : message;
    }
}
