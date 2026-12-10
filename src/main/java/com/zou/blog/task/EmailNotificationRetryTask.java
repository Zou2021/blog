package com.zou.blog.task;

import com.zou.blog.email.EmailNotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.util.Date;

/**
 * 邮件失败重试任务。
 */
@Slf4j
@Component
public class EmailNotificationRetryTask {

    @Resource
    private EmailNotificationService emailNotificationService;

    @Resource(name = "emailRetryScheduler")
    private ThreadPoolTaskScheduler emailRetryScheduler;

    @PostConstruct
    public void schedule() {
        emailRetryScheduler.scheduleWithFixedDelay(
                this::retryFailedNotifications,
                new Date(System.currentTimeMillis() + 30 * 1000L),
                60 * 1000L);
    }

    public void retryFailedNotifications() {
        try {
            int count = emailNotificationService.retryDueNotifications();
            if (count > 0) {
                log.info("邮件通知重试任务已调度 {} 条记录", count);
            }
        } catch (Exception e) {
            log.error("邮件通知重试任务执行失败", e);
        }
    }
}
