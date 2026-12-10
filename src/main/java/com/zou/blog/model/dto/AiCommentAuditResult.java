package com.zou.blog.model.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI评论审核结果DTO
 *
 * @author: AI Assistant
 * @date: 2026/03/19
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiCommentAuditResult {

    /**
     * 是否通过审核
     */
    private boolean approved;

    /**
     * 审核拒绝原因（审核未通过时）
     */
    private String rejectReason;

    /**
     * 审核置信度（0-1之间）
     */
    private double confidence;

    /**
     * 检测到的违规类型
     */
    private String violationType;

    /**
     * 原始AI响应内容
     */
    private String rawResponse;

    /**
     * 审核处理时间（毫秒）
     */
    private long processingTime;

    /**
     * 创建成功结果
     */
    public static AiCommentAuditResult success(double confidence) {
        return AiCommentAuditResult.builder()
                .approved(true)
                .confidence(confidence)
                .processingTime(0)
                .build();
    }

    /**
     * 创建拒绝结果
     */
    public static AiCommentAuditResult reject(String reason, String violationType, double confidence) {
        return AiCommentAuditResult.builder()
                .approved(false)
                .rejectReason(reason)
                .violationType(violationType)
                .confidence(confidence)
                .build();
    }
}
