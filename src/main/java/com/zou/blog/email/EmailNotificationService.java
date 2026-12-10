package com.zou.blog.email;

import com.zou.blog.mapper.custom.EmailNotificationMapper;
import com.zou.blog.model.domain.EmailNotification;
import com.zou.blog.model.enums.EmailNotificationType;
import com.zou.blog.util.CommentEmail;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.annotation.Resource;
import java.util.Date;
import java.util.List;

/**
 * 邮件通知建单、幂等控制与重试调度。
 */
@Slf4j
@Service
public class EmailNotificationService {

    private static final int DEFAULT_MAX_RETRIES = 3;
    private static final int RETRY_BATCH_SIZE = 50;
    private static final long STALE_SENDING_MILLIS = 10 * 60 * 1000L;

    @Resource
    private EmailNotificationMapper emailNotificationMapper;

    @Resource
    private EmailNotificationDeliveryService deliveryService;

    public void enqueue(String idempotencyKey,
                        EmailNotificationType type,
                        Integer commentId,
                        String recipient,
                        String subject,
                        String htmlContent) {
        if (recipient != null && !recipient.trim().isEmpty()) {
            // 库里还留着访客把完整邮箱填进 QQ 框造成的 xxx@qq.com@qq.com，这里统一修正；
            // 修不好的不合法地址直接跳过，免得建一张注定发送失败、还要重试三次的单。
            String deliverable = CommentEmail.normalize(recipient);
            if (deliverable == null) {
                log.info("收件人邮箱不合法，跳过邮件通知: key={}, type={}", idempotencyKey, type);
                return;
            }
            recipient = deliverable;
        }
        validate(idempotencyKey, type, recipient, subject, htmlContent);

        Date now = new Date();
        EmailNotification notification = new EmailNotification();
        notification.setIdempotencyKey(idempotencyKey);
        notification.setNotificationType(type.name());
        notification.setCommentId(commentId);
        notification.setRecipient(recipient);
        notification.setSubject(subject);
        notification.setHtmlContent(htmlContent);
        notification.setStatus("PENDING");
        notification.setRetryCount(0);
        notification.setMaxRetries(DEFAULT_MAX_RETRIES);
        notification.setCreateTime(now);
        notification.setUpdateTime(now);

        int inserted = emailNotificationMapper.insertIfAbsent(notification);
        if (inserted > 0) {
            log.info("邮件通知已建单: notificationId={}, key={}, type={}",
                    notification.getId(),
                    idempotencyKey,
                    type);
            dispatchAfterCommit(notification.getId());
            return;
        }

        EmailNotification existing =
                emailNotificationMapper.selectByIdempotencyKey(idempotencyKey);
        if (existing == null) {
            throw new IllegalStateException("邮件通知幂等记录写入失败: " + idempotencyKey);
        }
        log.info("邮件通知已存在，跳过重复建单: notificationId={}, key={}, status={}",
                existing.getId(),
                idempotencyKey,
                existing.getStatus());
        if (isImmediatelyRetryable(existing)) {
            dispatchAfterCommit(existing.getId());
        }
    }

    private void dispatchAfterCommit(Long id){
        if(TransactionSynchronizationManager.isActualTransactionActive()&&TransactionSynchronizationManager.isSynchronizationActive()){
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
                @Override public void afterCommit(){deliveryService.deliverAsync(id);}
            });
        }else deliveryService.deliverAsync(id);
    }

    public int retryDueNotifications() {
        int recovered = emailNotificationMapper.recoverStaleSending(
                new Date(System.currentTimeMillis() - STALE_SENDING_MILLIS));
        if (recovered > 0) {
            log.warn("已回收 {} 条超时邮件发送任务", recovered);
        }

        List<EmailNotification> due =
                emailNotificationMapper.selectDueNotifications(RETRY_BATCH_SIZE);
        for (EmailNotification notification : due) {
            deliveryService.deliverAsync(notification.getId());
        }
        return due.size();
    }

    private boolean isImmediatelyRetryable(EmailNotification notification) {
        if (!"PENDING".equals(notification.getStatus())
                && !"FAILED".equals(notification.getStatus())) {
            return false;
        }
        int retryCount = notification.getRetryCount() == null
                ? 0
                : notification.getRetryCount();
        int maxRetries = notification.getMaxRetries() == null
                ? DEFAULT_MAX_RETRIES
                : notification.getMaxRetries();
        Date nextRetryTime = notification.getNextRetryTime();
        return retryCount <= maxRetries
                && (nextRetryTime == null || !nextRetryTime.after(new Date()));
    }

    private void validate(String idempotencyKey,
                          EmailNotificationType type,
                          String recipient,
                          String subject,
                          String htmlContent) {
        if (idempotencyKey == null || idempotencyKey.trim().isEmpty()) {
            throw new IllegalArgumentException("邮件通知幂等键不能为空");
        }
        if (type == null) {
            throw new IllegalArgumentException("邮件通知类型不能为空");
        }
        if (recipient == null || recipient.trim().isEmpty()) {
            throw new IllegalArgumentException("邮件收件人不能为空");
        }
        if (subject == null || subject.trim().isEmpty()) {
            throw new IllegalArgumentException("邮件主题不能为空");
        }
        if (htmlContent == null || htmlContent.trim().isEmpty()) {
            throw new IllegalArgumentException("邮件内容不能为空");
        }
    }
}
