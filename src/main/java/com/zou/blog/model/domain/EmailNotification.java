package com.zou.blog.model.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 可持久化的邮件通知任务。
 */
@Data
@TableName("email_notification")
public class EmailNotification implements Serializable {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private String idempotencyKey;
    private String notificationType;
    private Integer commentId;
    private String recipient;
    private String subject;
    private String htmlContent;
    private String status;
    private Integer retryCount;
    private Integer maxRetries;
    private Date nextRetryTime;
    private String lastError;
    private Date sentTime;
    private Date createTime;
    private Date updateTime;
}
