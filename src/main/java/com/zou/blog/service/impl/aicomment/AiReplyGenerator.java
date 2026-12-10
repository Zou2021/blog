package com.zou.blog.service.impl.aicomment;

import com.zou.blog.util.BlogIdentity;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.EmojiService;
import com.zou.blog.service.impl.aicomment.AiCommentApiClient.AiApiCallResult;
import com.zou.blog.util.AiReplyEmojiPolicy;
import com.zou.blog.util.CommentAuditStatusCodec;
import com.zou.blog.util.CommentOrigin;
import com.zou.blog.util.EmojiImageUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

import static com.zou.blog.service.impl.aicomment.AiCommentApiClient.MULTIMODAL_MAX_TOKENS;
import static com.zou.blog.service.impl.aicomment.CommentAuthorRole.isBloggerWife;

/**
 * 生成 AI 回复：清洗评论、取回复链和整楼上下文、挑文章相关段落和可用表情，调模型；
 * 回复没通过校验或质量分不够时带着原因再试一次（共 2 次）。另有把回复文字包装成要保存的 AI 评论（buildAiReply）。
 * 2026-10-10 从 AiCommentServiceImpl 拆出（逻辑未改）。
 */
@Slf4j
public final class AiReplyGenerator {

    // 博主固定头像
    private static final String BLOGGER_AVATAR = "/img/bot.png";
    private static final int MAX_REPLY_GENERATION_ATTEMPTS = 2;
    private static final int MAX_ARTICLE_SUMMARY_CHARS = 1000;
    // AI回复固定IP
    private static final String AI_REPLY_IP = "59.51.13.44";
    // AI回复固定省份
    private static final String AI_REPLY_PROVINCE = "湖南省衡阳市蒸湘区";

    private final AiCommentProperties aiCommentProperties;
    private final ObjectMapper objectMapper;
    private final ArticleMapper articleMapper;
    private final EmojiService emojiService;
    private final AiCommentApiClient apiClient;
    private final AiCommentDiagnostics diagnostics;
    private final CommentThreadContext threadContext;
    /** 评论 HTML → 给模型看的文字（服务里的 cleanHtmlForAi，带上站内表情清单）。 */
    private final UnaryOperator<String> htmlToText;
    private boolean requiredReply;
    private boolean unrestrictedReply;
    public AiReplyGenerator unrestrictedReply(boolean value){unrestrictedReply=value;return this;}
    public AiReplyGenerator requiredReply(boolean value){requiredReply=value;return this;}
    private boolean validRequired(AiReplyDraft.Payload p){return com.zou.blog.util.TextUtils.isBlank(p.parseError)&&!com.zou.blog.util.TextUtils.isBlank(p.reply);}


    public AiReplyGenerator(
            AiCommentProperties aiCommentProperties,
            ObjectMapper objectMapper,
            ArticleMapper articleMapper,
            EmojiService emojiService,
            AiCommentApiClient apiClient,
            AiCommentDiagnostics diagnostics,
            CommentThreadContext threadContext,
            UnaryOperator<String> htmlToText) {
        this.aiCommentProperties = aiCommentProperties;
        this.objectMapper = objectMapper;
        this.articleMapper = articleMapper;
        this.emojiService = emojiService;
        this.apiClient = apiClient;
        this.diagnostics = diagnostics;
        this.threadContext = threadContext;
        this.htmlToText = htmlToText;
    }

    /**
     * 生成AI回复（简化版）：文章标题、摘要、正文按评论的 blogId 现查，查不到就不带。
     */
    public AiReplyResult generateReply(Comments originalComment) {
        String articleTitle = null;
        String articleSummary = null;
        String articleContent = null;

        // 尝试获取文章信息（评论为空时交给下面统一返回「评论信息不完整」）
        try {
            if (originalComment != null && originalComment.getBlogId() != null) {
                Article article = articleMapper.selectById(originalComment.getBlogId());
                if (article != null) {
                    articleTitle = article.getArticleTitle();
                    articleSummary = article.getArticleSummary();
                    articleContent = article.getArticleContent();
                }
            }
        } catch (Exception e) {
            log.warn("获取文章信息失败: blogId={}", originalComment == null ? null : originalComment.getBlogId());
        }

        return generateReply(
                originalComment, articleTitle, articleSummary, articleContent);
    }

    /**
     * 生成AI回复。articleSummary 为 null 时不带摘要（服务的三参数 generateReply 就是这样调的）。
     */
    public AiReplyResult generateReply(
            Comments originalComment,
            String articleTitle,
            String articleSummary,
            String articleContent) {
        long startTime = System.currentTimeMillis();
        boolean hasReviewableImage = false;

        if (!aiCommentProperties.isReplyEnabled() && !requiredReply) {
            log.warn("AI评论回复功能未启用");
            return AiReplyResult.fail("AI回复功能未启用");
        }

        if (originalComment == null || originalComment.getContent() == null) {
            return AiReplyResult.fail("评论信息不完整");
        }

        try {
            String locationAnswer = CommentReplyKnowledge.locationReply(originalComment);
            if (locationAnswer != null) {
                AiReplyResult located = AiReplyResult.success(locationAnswer, "ip-region", 1.0);
                located.setProcessingTime(System.currentTimeMillis() - startTime);
                return located;
            }
            Comments cleanedComment = new Comments();
            org.springframework.beans.BeanUtils.copyProperties(originalComment, cleanedComment);
            Set<String> emojis =
                    EmojiImageUtils.extractEmojisFromContent(
                            originalComment.getContent());
            String cleanedContent = htmlToText.apply(
                    EmojiImageUtils.replaceEmojisWithDescription(
                            originalComment.getContent()));
            cleanedComment.setContent(cleanedContent);

            AiReplyDraft.Category category = AiReplyDraft.classify(cleanedContent);
            // 回复链（楼主 → … → 被回复的那条）管图片；整楼（含同楼其它读者、其它分支）管文字上下文
            List<CommentThreadContext.Entry> replyChain =
                    threadContext.loadReplyChain(originalComment);
            List<CommentThreadContext.Entry> conversation =
                    threadContext.loadFloor(originalComment, replyChain);
            String cleanSummary = AiCommentContent.cleanArticleText(articleSummary);
            if (cleanSummary.length() > MAX_ARTICLE_SUMMARY_CHARS) {
                cleanSummary = cleanSummary.substring(
                        0, MAX_ARTICLE_SUMMARY_CHARS) + "……";
            }
            String relevantArticleContent = AiCommentContent.selectRelevantArticleContent(
                    articleContent, cleanedContent);
            Set<String> availableEmojis =
                    new LinkedHashSet<>(emojiService.getAvailableEmojiNames());
            Set<String> replyCandidateEmojis =
                    AiReplyEmojiPolicy.excludeReaderEmojis(
                            availableEmojis, emojis);

            List<CommentImageInputs.Input> imageInputs =
                    CommentImageInputs.forReply(originalComment, replyChain);
            hasReviewableImage = !imageInputs.isEmpty();

            String systemPrompt = unrestrictedReply
                    ? AiCommentPrompts.requiredReplySystem()
                    : AiCommentPrompts.replySystem(aiCommentProperties, isBloggerWife(cleanedComment), category);
            String retryFeedback = null;
            String lastError = "模型未返回可用回复";
            for (int attempt = 1;
                 attempt <= MAX_REPLY_GENERATION_ATTEMPTS;
                 attempt++) {
                String userPrompt = AiCommentPrompts.replyUser(
                        articleTitle,
                        cleanSummary,
                        relevantArticleContent,
                        emojis,
                        replyCandidateEmojis,
                        category,
                        retryFeedback);
                AiApiCallResult apiResult = apiClient.callUnifiedAiApi(
                        systemPrompt,
                        userPrompt,
                        imageInputs,
                        conversation,
                        cleanedComment,
                        (requiredReply || hasReviewableImage || AiReplyDraft.isDetailed(category))
                                ? MULTIMODAL_MAX_TOKENS
                                : aiCommentProperties.getMaxTokens(),
                        aiCommentProperties.getTemperature(),
                        answer -> {
                            AiReplyDraft.Payload candidate = AiReplyDraft.parse(answer, objectMapper);
                            if(unrestrictedReply)return validRequired(candidate);
                            return AiReplyDraft.validate(candidate, availableEmojis, emojis, category).isValid()
                                    && AiReplyDraft.evaluateQuality(AiReplyDraft.compose(candidate), cleanedContent, category, conversation)
                                    >= aiCommentProperties.getReplyQualityThreshold();
                        });

                AiReplyDraft.Payload payload = AiReplyDraft.parse(
                        apiResult.getContent(), objectMapper);
                if(unrestrictedReply){
                    if(!validRequired(payload)){lastError="AI未返回有效回复正文";continue;}
                    String text=AiReplyFormat.safeModelReply(payload.reply);
                    AiReplyResult result=AiReplyResult.success(text,apiResult.getModel(),1.0);result.setProcessingTime(System.currentTimeMillis()-startTime);return result;
                }
                AiReplyDraft.Validation validation = AiReplyDraft.validate(
                        payload, availableEmojis, emojis, category);
                if (!validation.isValid()) {
                    lastError = validation.getMessage();
                    retryFeedback = validation.getMessage();
                    log.warn(
                            "AI回复校验失败，准备重试: commentId={}, attempt={}, reason={}",
                            originalComment.getId(), attempt, validation.getMessage());
                    continue;
                }

                String cleanedReply = AiReplyDraft.compose(payload);
                double qualityScore = AiReplyDraft.evaluateQuality(
                        cleanedReply, cleanedContent, category, conversation);
                if (qualityScore < aiCommentProperties.getReplyQualityThreshold()) {
                    lastError = "回复过于模板化或与评论关联不足";
                    retryFeedback = lastError;
                    log.warn(
                            "AI回复质量不足，准备重试: commentId={}, attempt={}, score={}",
                            originalComment.getId(), attempt, qualityScore);
                    continue;
                }

                AiReplyResult result = AiReplyResult.success(
                        cleanedReply, apiResult.getModel(), qualityScore);
                result.setNeedManualReview(false);
                result.setProcessingTime(
                        System.currentTimeMillis() - startTime);
                log.info("AI回复生成完成: commentId={}, qualityScore={}",
                        originalComment.getId(), qualityScore);
                return result;
            }

            return AiReplyResult.fail(diagnostics.failureMessage(
                    hasReviewableImage ? "图片自动回复" : "文字自动回复",
                    new AiProviderException(
                            "COMMENT_AI_REPLY_VALIDATION_FAILED",
                            lastError)));

        } catch (Exception e) {
            if(requiredReply&&e instanceof com.total.ai.OfficialAiStop&&((com.total.ai.OfficialAiStop)e).getKind()==com.total.ai.OfficialAiStop.Kind.REFUSAL)
                return AiReplyResult.success("这个请求涉及受限内容，我不能按要求生成，可以帮你改成合规的表达或创作方案。","content-policy",1.0);
            log.error("AI生成回复时发生错误: commentId={}", originalComment.getId(), e);
            return AiReplyResult.fail(diagnostics.failureMessage(
                    hasReviewableImage
                            ? "图片自动回复"
                            : "文字自动回复",
                    e));
        }
    }

    /**
     * 保存AI回复：拼出要存的 AI 回复评论（写库在 AiCommentWorkflow 里由 completeAiReply 完成）。
     */
    static Comments buildAiReply(Comments originalComment, String replyContent) {
        Comments aiReply = new Comments();
        aiReply.setNickname("AI小助手");
        // 使用博主固定邮箱
        aiReply.setEmail(BlogIdentity.ownerEmail());
        // 转换表情标记为HTML图片，并在内容下方添加AI生成标识
        String markedContent = AiReplyFormat.withDisclaimer(replyContent);
        aiReply.setContent(markedContent);
        aiReply.setCreateTime(new Date());
        aiReply.setBlogId(originalComment.getBlogId());
        aiReply.setIsVisible(CommentAuditStatus.AI_REPLIED.getCode());
        // 使用博主固定头像
        aiReply.setAvatar(BLOGGER_AVATAR);
        // blog_url从原评论中获取，IP和省份使用固定值
        aiReply.setBlogUrl(originalComment.getBlogUrl());
        aiReply.setProvince(AI_REPLY_PROVINCE);
        aiReply.setIp(CommentAuditStatusCodec.encode(CommentOrigin.ai(AI_REPLY_IP),
                CommentAuditStatus.AI_REPLIED, null));
        aiReply.setUpdateTime(new Date());
        // 子评论sort值使用当前时间戳，与CommentInfoConverter逻辑一致
        aiReply.setSort(Integer.parseInt(String.valueOf(System.currentTimeMillis() / 990)));
        aiReply.setParentId(originalComment.getId());
        aiReply.setParentName(originalComment.getNickname());
        return aiReply;
    }
}
