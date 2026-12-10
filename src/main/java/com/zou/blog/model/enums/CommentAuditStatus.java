package com.zou.blog.model.enums;

import lombok.Getter;

/**
 * 评论审核状态枚举
 * 扩展原有的评论可见性状态，提供更细致的审核流程控制
 * <p>
 * 详细状态码（detailCode）由 CommentAuditStatusCodec 兼容存储在ip字段中，区分不同的审核状态
 * 可见性状态码（code）用于is_visible字段，0=不可见，1=可见
 *
 * @author: AI Assistant
 * @date: 2026/03/19
 */
@Getter
public enum CommentAuditStatus {

    /**
     * 待审核 - 新提交的评论，等待AI或人工审核
     */
    PENDING(0, 0, "待审核"),

    /**
     * 已通过 - 审核通过，正常显示
     */
    APPROVED(1, 1, "已通过"),

    /**
     * 已拒绝 - 审核未通过，包含拒绝原因
     */
    REJECTED(0, 4, "已拒绝"),

    /**
     * 审核失败 - AI审核服务异常或处理失败，前台提示用户但不发送邮件
     */
    AUDIT_FAILED(0, 6, "审核失败"),

    /**
     * AI回复中 - 审核通过，正在生成AI回复
     */
    AI_REPLYING(0, 2, "AI回复中"),

    /**
     * 已回复 - AI回复已完成
     */
    AI_REPLIED(1, 3, "已回复"),

    /**
     * AI回复失败 - AI回复生成失败
     */
    AI_REPLY_FAILED(0, 5, "AI回复失败"),

    /** Durable reply-only queue after approval; visible while waiting. */
    AI_REPLY_PENDING(1, 7, "待AI回复");

    // is_visible字段的值（0=不可见，1=可见）
    private final Integer code;
    // 详细状态码，由兼容编解码器存储在ip字段中
    private final Integer detailCode;
    private final String desc;

    CommentAuditStatus(Integer code, Integer detailCode, String desc) {
        this.code = code;
        this.detailCode = detailCode;
        this.desc = desc;
    }

    /**
     * 根据code获取枚举
     */
    public static CommentAuditStatus getByCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (CommentAuditStatus status : values()) {
            if (status.getCode().equals(code)) {
                return status;
            }
        }
        return null;
    }

    /**
     * 根据detailCode获取枚举
     */
    public static CommentAuditStatus getByDetailCode(Integer detailCode) {
        if (detailCode == null) {
            return null;
        }
        for (CommentAuditStatus status : values()) {
            if (status.getDetailCode().equals(detailCode)) {
                return status;
            }
        }
        return null;
    }

    /**
     * 判断是否可见状态
     */
    public static boolean isVisible(Integer code) {
        return APPROVED.getCode().equals(code) || AI_REPLIED.getCode().equals(code);
    }

    /**
     * 判断是否需要AI回复
     */
    public static boolean needAiReply(Integer code) {
        return APPROVED.getCode().equals(code);
    }

    /**
     * 判断是否审核未通过
     */
    public static boolean isRejected(Integer detailCode) {
        return REJECTED.getDetailCode().equals(detailCode)
                || AUDIT_FAILED.getDetailCode().equals(detailCode);
    }
}
