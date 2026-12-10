package com.zou.blog.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.email.EmailService;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiCommentAuditResult;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.service.AiCommentService;
import com.zou.blog.service.CommentImageDataUrlResolver;
import com.zou.blog.service.CommentService;
import com.zou.blog.service.EmojiService;
import com.zou.blog.service.PreferredAiClient;
import com.zou.blog.service.ImageGenerationResult;
import com.zou.blog.service.impl.aicomment.AiCommentApiClient;
import com.zou.blog.service.impl.aicomment.AiCommentAuditor;
import com.zou.blog.service.impl.aicomment.AiCommentContent;
import com.zou.blog.service.impl.aicomment.AiCommentDiagnostics;
import com.zou.blog.service.impl.aicomment.AiCommentNotifier;
import com.zou.blog.service.impl.aicomment.AiCommentWorkflow;
import com.zou.blog.service.impl.aicomment.AiReplyGenerator;
import com.zou.blog.service.impl.aicomment.CommentSensitiveWords;
import com.zou.blog.service.impl.aicomment.CommentThreadContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import javax.annotation.Resource;
import java.util.*;
import com.zou.blog.util.CommentOrigin;
import com.zou.blog.util.CommentAuditStatusCodec;

/**
 * AI评论审核与回复服务实现类：对外入口。审核（AiCommentAuditor）、生成回复（AiReplyGenerator）、
 * 审核 → 改状态 → 通知 → AI 回复的流程（AiCommentWorkflow）、对上游 chat/completions 的调用（AiCommentApiClient）
 * 在 {@code service.impl.aicomment} 包里（2026-10-10 拆出）；提示词、消息拼装、楼层上下文、图片挑选、回复校验、
 * 失败诊断、邮件也在那里（2026-10-09 拆出）。
 *
 * @author: AI Assistant
 * @date: 2026/03/19
 */
@Slf4j
@Service
public class AiCommentServiceImpl implements AiCommentService {
    @Resource
    private com.zou.blog.service.PublicAiGuard publicAiGuard;

    @Resource
    private AiCommentProperties aiCommentProperties;

    @Resource(name = "aiCommentRestTemplate")
    private RestTemplate restTemplate;

    @Resource(name = "aiCommentImageRestTemplate")
    private RestTemplate imageRestTemplate;

    @Resource
    private ObjectMapper objectMapper;

    @Resource
    private CommentsMapper commentsMapper;

    @Resource
    private ArticleMapper articleMapper;

    @Resource
    private CommentService commentService;

    @Resource
    private EmailService emailService;

    @Resource
    private EmojiService emojiService;

    @Resource
    private CommentImageDataUrlResolver commentImageDataUrlResolver;

    @Resource
    private PreferredAiClient preferredAiClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.zou.blog.service.CommentAiProvider commentAiProvider;
    private final java.util.concurrent.ConcurrentMap<Integer, Boolean> processing = new java.util.concurrent.ConcurrentHashMap<>();

    private PreferredAiClient preferredClient() { return commentAiProvider == null ? preferredAiClient : commentAiProvider.client(); }
    private AiCommentProperties executionProperties() { return commentAiProvider == null ? aiCommentProperties : commentAiProvider.executionProperties(); }
    private boolean unrestrictedReply(Comments comment) {
        if(comment==null)return false;
        String reason=CommentAuditStatusCodec.extractReason(comment.getIp());
        return CommentAuditStatusCodec.decode(comment.getIp(),comment.getIsVisible())==com.zou.blog.model.enums.CommentAuditStatus.AI_REPLY_PENDING
                || reason!=null&&reason.startsWith(CommentAuditStatusCodec.MANUAL_REPLY_PREFIX);
    }
    private boolean mustReply(Comments comment) {
        Comments parent=comment!=null&&comment.getParentId()!=null&&comment.getParentId()>0?commentsMapper.selectById(comment.getParentId()):null;
        return com.zou.blog.service.impl.aicomment.CommentReplyPolicy.mustReply(comment,parent);
    }


    // 敏感词正则表达式缓存（第一次审核时按当时的配置编译）
    private final CommentSensitiveWords sensitiveWords = new CommentSensitiveWords();

    /**
     * 审核评论内容
     */
    @Override
    public AiCommentAuditResult auditComment(Comments comment) {
        try (com.total.ai.AiGenerationScope ignored = com.total.ai.AiGenerationScope.open()) {
            return auditor().auditComment(comment);
        }
    }

    /**
     * 批量审核评论
     */
    @Override
    public List<AiCommentAuditResult> auditComments(List<Comments> comments) {
        List<AiCommentAuditResult> results = new ArrayList<>();
        for (Comments comment : comments) {
            results.add(auditComment(comment));
        }
        return results;
    }

    /**
     * 生成AI回复
     */
    @Override
    public AiReplyResult generateReply(Comments originalComment, String articleTitle, String articleContent) {
        try (com.total.ai.AiGenerationScope ignored = com.total.ai.AiGenerationScope.open()) {
            return generateReplyUntilComplete(originalComment, articleTitle, articleContent);
        }
    }

    private AiReplyResult generateReplyUntilComplete(Comments originalComment, String articleTitle, String articleContent) {
        AiReplyResult generatedImage = requestedImageReply(originalComment);
        if (generatedImage != null) return generatedImage;
        return replyGenerator(true).requiredReply(mustReply(originalComment)).unrestrictedReply(unrestrictedReply(originalComment)).generateReply(
                originalComment, articleTitle, null, articleContent);
    }

    /**
     * 生成AI回复（简化版）
     */
    @Override
    public AiReplyResult generateReply(Comments originalComment) {
        try (com.total.ai.AiGenerationScope ignored = com.total.ai.AiGenerationScope.open()) {
            return generateReplyUntilComplete(originalComment);
        }
    }

    private AiReplyResult generateReplyUntilComplete(Comments originalComment) {
        AiReplyResult generatedImage = requestedImageReply(originalComment);
        if (generatedImage != null) return generatedImage;
        return replyGenerator(true).requiredReply(mustReply(originalComment)).unrestrictedReply(unrestrictedReply(originalComment)).generateReply(originalComment);
    }

    /**
     * 处理评论审核和回复完整流程
     */
    @Override
    public boolean processComment(Integer commentId) {
        if (commentId == null) return false;
        if (processing.putIfAbsent(commentId, Boolean.TRUE) != null) {
            log.info("评论任务已在后台执行，忽略重复提交: commentId={}", commentId);
            return true;
        }
        try (com.total.ai.AiGenerationScope ignored = com.total.ai.AiGenerationScope.open()) { return workflow().processComment(commentId); }
        finally { processing.remove(commentId); }
    }

    /**
     * 重新处理审核失败的评论
     */
    @Override
    public boolean reprocessFailedComment(Integer commentId) {
        log.info("重新处理评论: commentId={}", commentId);
        return processComment(commentId);
    }

    /**
     * 检查服务是否可用
     */
    @Override
    public boolean isServiceAvailable() {
        if (!aiCommentProperties.isAuditEnabled() && !aiCommentProperties.isReplyEnabled()) {
            return false;
        }

        String apiKey = aiCommentProperties.getApiKey();
        if ((apiKey == null || apiKey.trim().isEmpty())
                && (preferredClient() == null || !preferredClient().isConfigured())) {
            return false;
        }

        // 可以尝试发送一个简单的测试请求
        try {
            String testPrompt = "Hello";
            apiClient().callUnifiedAiApi(
                    null,
                    testPrompt,
                    Collections.emptyList(),
                    Collections.emptyList(),
                    null,
                    10,
                    0.5);
            return true;
        } catch (Exception e) {
            log.warn("AI服务可用性检查失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public void notifyBloggerAiGaveUp(Integer commentId, String reason) {
        if (commentId == null) {
            return;
        }
        Comments comment = commentsMapper.selectById(commentId);
        if (comment == null) {
            return;
        }
        notifier().sendAuditFailedEmailToBlogger(comment, reason);
    }

    @Override
    public void notifySubmitterAfterManualApproval(Integer commentId) {
        if (commentId == null) {
            return;
        }
        Comments comment = commentsMapper.selectById(commentId);
        if (comment == null) {
            return;
        }
        com.zou.blog.model.enums.CommentAuditStatus state=com.zou.blog.util.CommentAuditStatusCodec.decode(comment.getIp(),comment.getIsVisible());
        if(state==com.zou.blog.model.enums.CommentAuditStatus.AI_REPLIED||state==com.zou.blog.model.enums.CommentAuditStatus.AI_REPLY_PENDING||state==com.zou.blog.model.enums.CommentAuditStatus.AI_REPLYING)return;
        // 博主和 AI 自己的内容不需要收通知
        String role = CommentOrigin.role(comment.getIp(), comment.getAvatar());
        if (CommentOrigin.ROLE_OWNER.equals(role) || CommentOrigin.ROLE_AI.equals(role)) {
            log.info("博主或AI内容，人工通过后不发通知: commentId={}", commentId);
            return;
        }
        notifier().sendApprovalFallback(comment);
    }

    /** 评论 HTML → 给模型看的文字（表情、站内图片换成标记）。 */
    private String cleanHtmlForAi(String content) {
        if (content == null || content.isEmpty()) {
            return "";
        }
        return AiCommentContent.cleanHtmlForAi(content, emojiService.getAvailableEmojiNames());
    }

    // 下面几个按当前字段现建：测试里字段是 new 出来以后再逐个注入的，不能在构造时就固定下来。

    private AiCommentDiagnostics diagnostics() {
        return new AiCommentDiagnostics(executionProperties(), objectMapper);
    }

    private CommentThreadContext threadContext() {
        return new CommentThreadContext(commentsMapper, this::cleanHtmlForAi);
    }

    private AiCommentNotifier notifier() {
        return new AiCommentNotifier(articleMapper, commentsMapper, commentService, emailService);
    }

    private AiCommentApiClient apiClient() {
        return apiClient(true);
    }

    private AiCommentApiClient apiClient(boolean usePreferredText) {
        return new AiCommentApiClient(executionProperties(), restTemplate, imageRestTemplate,
                objectMapper, commentImageDataUrlResolver, diagnostics(), usePreferredText ? preferredClient() : null);
    }

    private AiReplyResult requestedImageReply(Comments originalComment) {
        if (preferredClient() == null || originalComment == null || !aiCommentProperties.isReplyEnabled() && !mustReply(originalComment)) return null;
        long started = System.currentTimeMillis();
        if (com.zou.blog.service.ExplicitImageRequest.currentText(originalComment.getContent()).trim().isEmpty()) return null;
        com.zou.blog.service.impl.aicomment.CommentImageRequestContext previous =
                com.zou.blog.service.impl.aicomment.CommentImageRequestContext.resolve(originalComment,
                        threadContext().loadReplyChainForImageIntent(originalComment));
        ImageGenerationResult attempt;
        try {
            attempt = preferredClient().requestThreadImage(originalComment.getContent(),
                    previous == null ? "" : previous.getDescription(), previous == null ? 0 : previous.getImageUrls().size(),
                    () -> previous == null ? java.util.Collections.emptyList()
                            : commentImageDataUrlResolver.resolveOriginalAll(previous.getImageUrls()),
                    units -> { if (publicAiGuard != null) publicAiGuard.commentImage(originalComment, units); });
        } catch (RuntimeException unavailableReference) {
            if(mustReply(originalComment))return AiReplyResult.success("暂时无法读取参考图片，不能确认其中的细节。请重新上传参考图，我再按你的要求处理。","image-context",1.0);
            return AiReplyResult.fail("暂时无法读取参考图片，请稍后重试。");
        }
        if(attempt==null)return null;
        if (attempt.getStatus() == ImageGenerationResult.Status.NOT_REQUESTED) return null;
        if(attempt.getStatus()==ImageGenerationResult.Status.NEEDS_REFERENCE||attempt.getStatus()==ImageGenerationResult.Status.RATE_LIMITED||attempt.getStatus()==ImageGenerationResult.Status.UNSUPPORTED)return AiReplyResult.success(
                org.springframework.web.util.HtmlUtils.htmlEscape(attempt.getMessage()),"image-clarification",1.0);
        if (attempt.getStatus() == ImageGenerationResult.Status.REJECTED) {
            if(mustReply(originalComment))return AiReplyResult.success(org.springframework.web.util.HtmlUtils.htmlEscape(attempt.getMessage()),"image-policy",1.0);
            return AiReplyResult.reject(attempt.getMessage());
        }
        if (attempt.getStatus() == ImageGenerationResult.Status.FAILED){
            AiReplyResult failed=AiReplyResult.fail(attempt.getMessage());failed.setImageRequest(true);return failed;
        }
        String imageUrl = attempt.getUrl();
        log.info("评论图片生成完成: commentId={}, operation={}, model={}, references={}",originalComment.getId(),
                attempt.getAction(),preferredClient().imageModel(),"generate".equals(attempt.getAction())?0:previous==null?0:previous.getImageUrls().size());
        StringBuilder mediaHtml=new StringBuilder();for(String url:attempt.getUrls())mediaHtml.append("<img src=\"").append(org.springframework.web.util.HtmlUtils.htmlEscape(url)).append("\" alt=\"AI生成的图片\" class=\"comment-photo\" loading=\"lazy\">");
        if (attempt.getMessage() != null) {
            mediaHtml.append("<p>").append(org.springframework.web.util.HtmlUtils.htmlEscape(attempt.getMessage())).append("</p>");
        }
        AiReplyResult result = AiReplyResult.success(mediaHtml.toString(),preferredClient().imageModel(),1.0);
        result.setProcessingTime(System.currentTimeMillis() - started);
        result.setNeedManualReview(false);
        result.setImageRequest(true);
        return result;
    }

    private AiCommentAuditor auditor() {
        return new AiCommentAuditor(executionProperties(), objectMapper, apiClient(), diagnostics(),
                sensitiveWords, this::cleanHtmlForAi);
    }

    private AiReplyGenerator replyGenerator(boolean usePreferredText) {
        return new AiReplyGenerator(executionProperties(), objectMapper, articleMapper, emojiService,
                apiClient(usePreferredText), diagnostics(), threadContext(), this::cleanHtmlForAi);
    }

    /** 审核和生成回复传服务自己的方法进去：流程里调到的仍是本实例的 auditComment / generateReply。 */
    private AiCommentWorkflow workflow() {
        if(preferredClient()!=null)return new AiCommentWorkflow(executionProperties(),commentsMapper,commentService,notifier(),
                diagnostics(),this::auditComment,this::generateTextReply,this::requestedImageReply);
        return new AiCommentWorkflow(executionProperties(), commentsMapper, commentService, notifier(),
                diagnostics(), this::auditComment, this::generateReply);
    }
    private AiReplyResult generateTextReply(Comments comment){
        return replyGenerator(true).requiredReply(mustReply(comment)).unrestrictedReply(unrestrictedReply(comment)).generateReply(comment);
    }

}
