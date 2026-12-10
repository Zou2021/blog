package com.zou.blog.model.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI回复结果DTO
 *
 * @author: AI Assistant
 * @date: 2026/03/19
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiReplyResult {

    /**
     * 是否成功生成回复
     */
    private boolean success;

    /**
     * AI生成的回复内容
     */
    private String replyContent;

    /**
     * 错误信息（生成失败时）
     */
    private String errorMessage;

    /**
     * 回复生成时间（毫秒）
     */
    private long processingTime;

    /**
     * 使用的AI模型
     */
    private String model;

    /**
     * 回复质量评分（0-1之间）
     */
    private double qualityScore;

    /**
     * 是否需要人工复核
     */
    private boolean needManualReview;

    /** The current image request was refused by content policy, not a provider outage. */
    private boolean rejected;
    /** Image intent/safety/generation has not completed; do not notify unrelated readers yet. */
    private boolean imageRequest;

    /**
     * 创建成功结果
     */
    public static AiReplyResult success(String content, String model, double qualityScore) {
        return AiReplyResult.builder()
                .success(true)
                .replyContent(content)
                .model(model)
                .qualityScore(qualityScore)
                .needManualReview(qualityScore < 0.6)
                .build();
    }

    /**
     * 创建失败结果
     */
    public static AiReplyResult fail(String errorMessage) {
        return AiReplyResult.builder()
                .success(false)
                .errorMessage(errorMessage)
                .build();
    }

    public static AiReplyResult reject(String reason) {
        return AiReplyResult.builder().success(false).rejected(true).errorMessage(reason).build();
    }
}
