package com.zou.blog.mapper.custom;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zou.blog.model.domain.EmailNotification;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Date;
import java.util.List;

/**
 * 邮件通知任务持久化。
 */
@Mapper
public interface EmailNotificationMapper extends BaseMapper<EmailNotification> {

    @Update("CREATE TABLE IF NOT EXISTS `email_notification` ("
            + "`id` bigint NOT NULL AUTO_INCREMENT,"
            + "`idempotency_key` varchar(128) NOT NULL,"
            + "`notification_type` varchar(48) NOT NULL,"
            + "`comment_id` int NULL,"
            + "`recipient` varchar(255) NOT NULL,"
            + "`subject` varchar(255) NOT NULL,"
            + "`html_content` mediumtext NOT NULL,"
            + "`status` varchar(20) NOT NULL DEFAULT 'PENDING',"
            + "`retry_count` int NOT NULL DEFAULT 0,"
            + "`max_retries` int NOT NULL DEFAULT 3,"
            + "`next_retry_time` datetime NULL,"
            + "`last_error` varchar(1000) NULL,"
            + "`sent_time` datetime NULL,"
            + "`create_time` datetime NOT NULL,"
            + "`update_time` datetime NOT NULL,"
            + "PRIMARY KEY (`id`),"
            + "UNIQUE KEY `uk_email_notification_idempotency` (`idempotency_key`),"
            + "KEY `idx_email_notification_retry` (`status`,`next_retry_time`),"
            + "KEY `idx_email_notification_comment` (`comment_id`,`notification_type`)"
            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci")
    void createTableIfAbsent();

    @Insert("INSERT IGNORE INTO email_notification ("
            + "idempotency_key, notification_type, comment_id, recipient, subject, html_content,"
            + "status, retry_count, max_retries, next_retry_time, create_time, update_time"
            + ") VALUES ("
            + "#{idempotencyKey}, #{notificationType}, #{commentId}, #{recipient}, #{subject},"
            + "#{htmlContent}, #{status}, #{retryCount}, #{maxRetries}, #{nextRetryTime},"
            + "#{createTime}, #{updateTime})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertIfAbsent(EmailNotification notification);

    @Select("SELECT * FROM email_notification WHERE idempotency_key = #{idempotencyKey} LIMIT 1")
    EmailNotification selectByIdempotencyKey(@Param("idempotencyKey") String idempotencyKey);

    @Update("UPDATE email_notification SET status = 'SENDING', update_time = NOW() "
            + "WHERE id = #{id} AND status IN ('PENDING','FAILED') "
            + "AND retry_count <= max_retries "
            + "AND (next_retry_time IS NULL OR next_retry_time <= NOW())")
    int claimForSending(@Param("id") Long id);

    @Update("UPDATE email_notification SET status = 'SENT', sent_time = NOW(), "
            + "next_retry_time = NULL, last_error = NULL, update_time = NOW() WHERE id = #{id}")
    int markSent(@Param("id") Long id);

    @Update("UPDATE email_notification SET status = 'FAILED', retry_count = retry_count + 1, "
            + "next_retry_time = #{nextRetryTime}, last_error = #{lastError}, update_time = NOW() "
            + "WHERE id = #{id} AND status = 'SENDING'")
    int markFailed(@Param("id") Long id,
                   @Param("lastError") String lastError,
                   @Param("nextRetryTime") Date nextRetryTime);

    @Select("SELECT * FROM email_notification "
            + "WHERE status IN ('PENDING','FAILED') AND retry_count <= max_retries "
            + "AND (next_retry_time IS NULL OR next_retry_time <= NOW()) "
            + "ORDER BY create_time ASC LIMIT #{limit}")
    List<EmailNotification> selectDueNotifications(@Param("limit") int limit);

    @Update("UPDATE email_notification SET status = 'FAILED', retry_count = retry_count + 1, "
            + "next_retry_time = NOW(), last_error = '发送任务超时，已重新排队', update_time = NOW() "
            + "WHERE status = 'SENDING' AND update_time < #{cutoffTime} "
            + "AND retry_count <= max_retries")
    int recoverStaleSending(@Param("cutoffTime") Date cutoffTime);
}
