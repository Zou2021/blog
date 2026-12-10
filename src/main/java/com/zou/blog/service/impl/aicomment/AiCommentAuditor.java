package com.zou.blog.service.impl.aicomment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiCommentAuditResult;
import com.zou.blog.service.CommentImageDataUrlResolver;
import com.zou.blog.service.impl.aicomment.AiCommentApiClient.AiApiCallResult;
import com.zou.blog.util.CommentExternalLinks;
import com.zou.blog.util.EmojiImageUtils;
import com.zou.blog.util.TextUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;

import static com.zou.blog.service.impl.aicomment.AiCommentApiClient.MULTIMODAL_MAX_TOKENS;
import static com.zou.blog.service.impl.aicomment.CommentAuthorRole.isBlogger;

/**
 * 评论审核：外链、图片张数、本地敏感词这几条硬规则先拦，剩下的交给模型；模型结果按结构化 JSON 严格解析，
 * 置信度不到门槛的交人工。调用或解析失败时拒绝并带上诊断信息（AUDIT_FAILED）。
 * 2026-10-10 从 AiCommentServiceImpl 拆出；同日纯文字审核改为与图片同样严格解析并按门槛交人工。
 */
@Slf4j
public final class AiCommentAuditor {

    private final AiCommentProperties aiCommentProperties;
    private final ObjectMapper objectMapper;
    private final AiCommentApiClient apiClient;
    private final AiCommentDiagnostics diagnostics;
    private final CommentSensitiveWords sensitiveWords;
    /** 评论 HTML → 给模型看的文字（服务里的 cleanHtmlForAi，带上站内表情清单）。 */
    private final UnaryOperator<String> htmlToText;

    public AiCommentAuditor(
            AiCommentProperties aiCommentProperties,
            ObjectMapper objectMapper,
            AiCommentApiClient apiClient,
            AiCommentDiagnostics diagnostics,
            CommentSensitiveWords sensitiveWords,
            UnaryOperator<String> htmlToText) {
        this.aiCommentProperties = aiCommentProperties;
        this.objectMapper = objectMapper;
        this.apiClient = apiClient;
        this.diagnostics = diagnostics;
        this.sensitiveWords = sensitiveWords;
        this.htmlToText = htmlToText;
    }

    /**
     * 审核评论内容
     */
    public AiCommentAuditResult auditComment(Comments comment) {
        long startTime = System.currentTimeMillis();

        if (!aiCommentProperties.isAuditEnabled()) {
            log.warn("AI评论审核功能未启用");
            return AiCommentAuditResult.success(1.0);
        }

        if (comment == null || comment.getContent() == null || comment.getContent().trim().isEmpty()) {
            return AiCommentAuditResult.reject("评论内容为空", "EMPTY_CONTENT", 1.0);
        }

        Set<String> emojis =
                EmojiImageUtils.extractEmojisFromContent(comment.getContent());
        String content = htmlToText.apply(
                EmojiImageUtils.replaceEmojisWithDescription(
                        comment.getContent()));
        String nickname = comment.getNickname() != null ? comment.getNickname() : "";

        // 0. 外链与图片（2026-10-06）：除了表情包、评论框上传的图片和本站链接，评论里出现网址一律拒绝——以前靠模型
        //    对着网址按「外部链接」拒，不是硬规则；图片最多 4 张（含表情包），以前超过时只审前 4 张、其余直接放过。
        //    博主本人的评论不受外链这条限制。
        if (!isBlogger(comment)) {
            List<String> externalLinks = CommentExternalLinks.find(comment.getContent());
            if (!externalLinks.isEmpty()) {
                log.warn("评论含外部链接，拒绝通过: commentId={}, links={}", comment.getId(), externalLinks);
                return AiCommentAuditResult.reject(
                        "评论里不能带外部链接（表情包和评论框上传的图片除外）", "EXTERNAL_LINK", 1.0);
            }
        }
        int imageCount = CommentImageDataUrlResolver
                .extractTrustedImageUrls(comment.getContent(), Integer.MAX_VALUE).size();
        if (imageCount > CommentImageInputs.MAX_COMMENT_IMAGE_INPUTS) {
            log.warn("评论图片 {} 张，超过 {} 张，拒绝通过: commentId={}",
                    imageCount, CommentImageInputs.MAX_COMMENT_IMAGE_INPUTS, comment.getId());
            return AiCommentAuditResult.reject(
                    "一条评论最多 " + CommentImageInputs.MAX_COMMENT_IMAGE_INPUTS + " 张图片（含表情包）",
                    "TOO_MANY_IMAGES", 1.0);
        }

        // 1. 本地敏感词预筛选（检查内容和昵称）
        if (aiCommentProperties.isEnableLocalFilter()) {
            if (sensitiveWords.contains(content, aiCommentProperties)) {
                log.warn("评论内容包含敏感词，拒绝通过: commentId={}", comment.getId());
                return AiCommentAuditResult.reject("评论包含敏感内容", "SENSITIVE_WORD", 1.0);
            }
            if (sensitiveWords.contains(nickname, aiCommentProperties)) {
                log.warn("评论昵称包含敏感词，拒绝通过: commentId={}, nickname={}", comment.getId(), nickname);
                return AiCommentAuditResult.reject("昵称包含敏感内容", "SENSITIVE_NICKNAME", 1.0);
            }
        }

        // 2. AI审核
        boolean hasReviewableImage = CommentImageInputs.containsReviewableImage(
                comment.getContent());
        try {
            List<CommentImageInputs.Input> imageInputs =
                    CommentImageInputs.forCurrentComment(comment);
            hasReviewableImage = !imageInputs.isEmpty();

            String input = AiCommentPrompts.auditInput(content, nickname, emojis);
            AiApiCallResult apiResult = apiClient.callUnifiedAiApi(
                    AiCommentPrompts.auditSystem(),
                    input,
                    imageInputs,
                    Collections.emptyList(),
                    null,
                    hasReviewableImage ? MULTIMODAL_MAX_TOKENS : 200,
                    0.3);
            String response = apiResult.getContent();

            AiCommentAuditResult result = parseAuditResponse(response, hasReviewableImage);
            result.setProcessingTime(System.currentTimeMillis() - startTime);
            result.setRawResponse(response);

            log.info("评论审核完成: commentId={}, approved={}, confidence={}",
                    comment.getId(), result.isApproved(), result.getConfidence());

            return result;

        } catch (Exception e) {
            log.error("AI审核评论时发生错误: commentId={}", comment.getId(), e);
            return AiCommentAuditResult.reject(
                    diagnostics.failureMessage(
                            hasReviewableImage ? "图片留言审核" : "文字留言审核",
                            e),
                    "AUDIT_FAILED",
                    0.0);
        }
    }

    /**
     * 文字和图片审核共用一套解析：模型必须按提示词返回 {"approved": 布尔, "confidence": 数字, "reason": 文字}。
     * 拿不到这两个字段、或置信度低于 ai.comment.audit-confidence-threshold 时抛出，由调用处记为审核失败——
     * 评论进「审核失败」、博主收到邮件人工处理。
     *
     * <p>2026-10-10 之前纯文字审核是宽松解析：不是 JSON 就按关键词猜（「内容不合规」因为含「合规」被放行），
     * 解析失败默认放行 0.5、看不出结论默认放行 0.6，门槛配置也从没读过。现在拿不准的一律交人工，不再替模型放行。</p>
     */
    private AiCommentAuditResult parseAuditResponse(String response, boolean image) throws Exception {
        String kind = image ? "图片审核" : "文字审核";
        if (TextUtils.isBlank(response)) {
            throw new IllegalArgumentException(kind + "返回内容为空");
        }
        int start = response.indexOf("{");
        int end = response.lastIndexOf("}");
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException(kind + "未返回JSON结果");
        }
        JsonNode jsonNode = objectMapper.readTree(
                response.substring(start, end + 1));
        if (!jsonNode.has("approved")
                || !jsonNode.path("approved").isBoolean()
                || !jsonNode.has("confidence")
                || !jsonNode.path("confidence").isNumber()) {
            throw new IllegalArgumentException(kind + "JSON字段不完整");
        }

        boolean approved = jsonNode.path("approved").asBoolean();
        double confidence = jsonNode.path("confidence").asDouble();
        if (!Double.isFinite(confidence) || confidence < 0 || confidence > 1) {
            throw new IllegalArgumentException(kind + "置信度不在有效范围");
        }
        double threshold = aiCommentProperties.getAuditConfidenceThreshold();
        if (!(confidence >= threshold)) {
            throw new AiProviderException(
                    "COMMENT_AI_LOW_CONFIDENCE",
                    String.format(Locale.ROOT, "模型%s，但置信度 %.2f 低于门槛 %.2f，交人工审核",
                            approved ? "判定通过" : "判定不通过", confidence, threshold));
        }
        String reason = jsonNode.path("reason").asText("");
        if (approved) {
            return AiCommentAuditResult.success(confidence);
        }
        if (TextUtils.isBlank(reason)) {
            reason = image ? "图片内容未通过审核" : "内容不符合社区规范";
        }
        return AiCommentAuditResult.reject(
                reason,
                "POLICY_VIOLATION",
                confidence);
    }
}
