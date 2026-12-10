package com.zou.blog.model.enums;

/**
 * 评论邮件通知类型。
 */
public enum EmailNotificationType {
    BLOGGER_NEW_COMMENT,
    PARENT_COMMENT_REPLY,
    COMMENT_APPROVED_AND_REPLIED,
    COMMENT_APPROVED_FALLBACK,
    /** AI 审核重试耗尽仍失败，提醒博主手动审核。 */
    BLOGGER_AUDIT_FAILED,
    /** A user comment/reply was blocked and needs the blogger's review. */
    BLOGGER_COMMENT_BLOCKED,
    ADMIN_IP_BANNED,
    MINIAPP_NEW_FEEDBACK
}
