package com.zou.blog.service.impl.aicomment;

import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiCommentAuditResult;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.CommentService;
import com.zou.blog.service.ExplicitImageRequest;
import com.zou.blog.util.CommentAuditStatusCodec;
import lombok.extern.slf4j.Slf4j;

import java.util.function.Function;

import static com.zou.blog.service.impl.aicomment.CommentAuthorRole.isBlogger;

/**
 * 一条评论的完整处理：审核 → 改状态 → 通知相关的人 → AI 回复 → 保存回复并通知留言者。
 * 每次改状态都带「期望的当前状态」，人工先处理过就放弃这次结果；只有待审、审核失败、回复失败三种状态会进来，
 * 回复失败的只重做回复阶段。
 * 审核和生成回复走服务自己的 auditComment / generateReply（与拆分前一样经过服务实例）。
 * 2026-10-10 从 AiCommentServiceImpl 拆出（逻辑未改）。
 */
@Slf4j
public final class AiCommentWorkflow {

    private final AiCommentProperties aiCommentProperties;
    private final CommentsMapper commentsMapper;
    private final CommentService commentService;
    private final AiCommentNotifier notifier;
    private final AiCommentDiagnostics diagnostics;
    private final Function<Comments, AiCommentAuditResult> auditComment;
    private final Function<Comments, AiReplyResult> generateReply;
    private final Function<Comments, AiReplyResult> imageReply;

    public AiCommentWorkflow(
            AiCommentProperties aiCommentProperties,
            CommentsMapper commentsMapper,
            CommentService commentService,
            AiCommentNotifier notifier,
            AiCommentDiagnostics diagnostics,
            Function<Comments, AiCommentAuditResult> auditComment,
            Function<Comments, AiReplyResult> generateReply) {
        this(aiCommentProperties,commentsMapper,commentService,notifier,diagnostics,auditComment,generateReply,null);
    }

    public AiCommentWorkflow(AiCommentProperties aiCommentProperties,CommentsMapper commentsMapper,
            CommentService commentService,AiCommentNotifier notifier,AiCommentDiagnostics diagnostics,
            Function<Comments,AiCommentAuditResult> auditComment,Function<Comments,AiReplyResult> generateReply,
            Function<Comments,AiReplyResult> imageReply) {
        this.aiCommentProperties = aiCommentProperties;
        this.commentsMapper = commentsMapper;
        this.commentService = commentService;
        this.notifier = notifier;
        this.diagnostics = diagnostics;
        this.auditComment = auditComment;
        this.generateReply = generateReply;
        this.imageReply=imageReply;
    }

    /**
     * 处理评论审核和回复完整流程
     */
    public boolean processComment(Integer commentId) {
        log.info("开始处理评论审核和回复流程: commentId={}", commentId);

        try {
            // 1. 获取评论
            Comments comment = commentsMapper.selectById(commentId);
            if (comment == null) {
                log.error("评论不存在: commentId={}", commentId);
                return false;
            }

            CommentAuditStatus initialStatus = CommentAuditStatusCodec.decode(
                    comment.getIp(),
                    comment.getIsVisible());
            if (!isAiProcessable(initialStatus)) {
                log.info("评论已被人工处理或处于终态，跳过AI处理: commentId={}, status={}",
                        commentId, initialStatus);
                return true;
            }
            if(initialStatus==CommentAuditStatus.AI_REPLY_PENDING)return processAiReply(comment,initialStatus);
            if (initialStatus == CommentAuditStatus.AI_REPLY_FAILED) {
                log.info("评论审核已通过，仅重试AI回复阶段: commentId={}", commentId);
                return processAiReply(comment, CommentAuditStatus.AI_REPLY_FAILED);
            }

            // 2. 审核评论
            AiCommentAuditResult auditResult = auditComment.apply(comment);

            if (!auditResult.isApproved()) {
                CommentAuditStatus failedStatus = "AUDIT_FAILED".equals(auditResult.getViolationType())
                        ? CommentAuditStatus.AUDIT_FAILED
                        : CommentAuditStatus.REJECTED;
                // 屏蔽状态的博主复核提醒由持久层同事务建单；不通知被屏蔽者或父评论作者。
                if (!updateCommentStatus(
                        commentId,
                        failedStatus,
                        auditResult.getRejectReason(),
                        CommentAuditStatus.PENDING,
                        CommentAuditStatus.AUDIT_FAILED)) {
                    log.info("AI审核结果已过期，保留当前人工状态: commentId={}", commentId);
                    return true;
                }
                log.info("评论审核未通过或审核失败，已停止后续通知: commentId={}, status={}, reason={}",
                        commentId, failedStatus.getDesc(), auditResult.getRejectReason());

                // AI 自身失败（重试耗尽）时提醒博主手动审核；内容违规被正常拒绝不打扰。
                if (failedStatus == CommentAuditStatus.AUDIT_FAILED) {
                    notifier.sendAuditFailedEmailToBlogger(comment, auditResult.getRejectReason());
                }

                return true;
            }

            Comments replyParent=comment.getParentId()!=null&&comment.getParentId()>0?commentsMapper.selectById(comment.getParentId()):null;
            CommentAuditStatus approved=CommentReplyPolicy.mustReply(comment,replyParent)?CommentAuditStatus.AI_REPLY_PENDING:CommentAuditStatus.APPROVED;
            // 3. 审核通过，更新状态
            if (!updateCommentStatus(
                    commentId,
                    approved,
                    null,
                    CommentAuditStatus.PENDING,
                    CommentAuditStatus.AUDIT_FAILED)) {
                log.info("AI审核通过结果已过期，保留当前人工状态: commentId={}", commentId);
                return true;
            }
            log.info("评论审核通过: commentId={}", commentId);

            // Image intent is semantic, so related-reader notifications wait until routing/safety has completed.

            // 5. 非博主留言只在AI回复完成后收到一封合并邮件；
            // AI回复失败时改为发送一封审核通过邮件。
            return processAiReply(comment, approved);

        } catch (Exception e) {
            log.error("处理评论时发生错误: commentId={}", commentId, e);
            return false;
        }
    }

    private boolean processAiReply(Comments comment,
                                   CommentAuditStatus expectedInitialStatus) {
        Integer commentId = comment.getId();
        Long existing=commentsMapper.selectCount(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Comments>().eq("parent_id",commentId).likeRight("ip","ai:"));
        if(existing!=null&&existing>0){updateCommentStatus(commentId,CommentAuditStatus.AI_REPLIED,null,expectedInitialStatus);return true;}
        Comments parent = comment.getParentId() != null && comment.getParentId() > 0 ? commentsMapper.selectById(comment.getParentId()) : null;
        boolean required=CommentReplyPolicy.mustReply(comment,parent);
        String priorReason=CommentAuditStatusCodec.extractReason(comment.getIp());
        boolean manual=CommentAuditStatusCodec.decode(comment.getIp(),comment.getIsVisible())==CommentAuditStatus.AI_REPLY_PENDING || priorReason!=null&&priorReason.startsWith(CommentAuditStatusCodec.MANUAL_REPLY_PREFIX);
        String manualPrefix=manual?CommentAuditStatusCodec.MANUAL_REPLY_PREFIX:"";
        boolean replyEnabled = aiCommentProperties.isReplyEnabled() || required;
        boolean imageRequest = ExplicitImageRequest.isCandidate(comment.getContent());
        boolean claimed=imageReply!=null;
        AiReplyResult routedImage=null;
        if(claimed){
            if(!updateCommentStatus(commentId,CommentAuditStatus.AI_REPLYING,manual?manualPrefix:null,expectedInitialStatus))return true;
            routedImage=imageReply.apply(comment);
            imageRequest=routedImage!=null;
        }
        // 博主的普通留言不参与 AI 回复；明确的生图请求仍进入内容审核与生成。
        // 判定走全站唯一那套 role()——
        // 留言只填 QQ、昵称、内容，博主从不登录后台，只认 owner: 前缀会漏判
        // （实测 2026-09-10 博主留言 2592 就被 AI 回复了）。
        boolean bloggerComment = isBlogger(comment);
        if (bloggerComment && !imageRequest && !required) {
            if (claimed||expectedInitialStatus == CommentAuditStatus.AI_REPLY_FAILED) {
                updateCommentStatus(
                        commentId,
                        CommentAuditStatus.APPROVED,
                        null,
                        claimed?CommentAuditStatus.AI_REPLYING:CommentAuditStatus.AI_REPLY_FAILED);
            }
            log.info("博主留言，跳过AI回复和提交者邮件: commentId={}", commentId);
            notifyRelated(comment);
            return true;
        }

        if (!imageRequest&&!required && !CommentReplyPolicy.shouldReply(comment, parent)) {
            if (claimed||expectedInitialStatus == CommentAuditStatus.AI_REPLY_FAILED)
                updateCommentStatus(commentId, CommentAuditStatus.APPROVED, null, claimed?CommentAuditStatus.AI_REPLYING:expectedInitialStatus);
            notifier.sendApprovalFallback(comment);
            notifyRelated(comment);
            return true;
        }

        if (!replyEnabled&&!imageRequest) {
            if (claimed||expectedInitialStatus == CommentAuditStatus.AI_REPLY_FAILED) {
                if (!updateCommentStatus(
                        commentId,
                        CommentAuditStatus.APPROVED,
                        null,
                        claimed?CommentAuditStatus.AI_REPLYING:CommentAuditStatus.AI_REPLY_FAILED)) {
                    return true;
                }
            }
            notifyRelated(comment);
            notifier.sendApprovalFallback(comment);
            log.info("AI回复功能未启用，已创建审核通过通知: commentId={}", commentId);
            return true;
        }

        if (!claimed&&!updateCommentStatus(
                commentId,
                CommentAuditStatus.AI_REPLYING,
                manual?manualPrefix:null,
                expectedInitialStatus)) {
            log.info("评论状态已被人工修改，取消AI回复: commentId={}", commentId);
            return true;
        }

        AiReplyResult replyResult = routedImage!=null?routedImage:generateReply.apply(comment);
        if (replyResult.isRejected()) {
            updateCommentStatus(commentId, CommentAuditStatus.REJECTED, replyResult.getErrorMessage(), CommentAuditStatus.AI_REPLYING);
            log.info("生图请求被内容策略拒绝: commentId={}", commentId);
            return true;
        }
        if (!replyResult.isSuccess()) {
            boolean updated = updateCommentStatus(
                    commentId,
                    CommentAuditStatus.AI_REPLY_FAILED,
                    manualPrefix + replyResult.getErrorMessage(),
                    CommentAuditStatus.AI_REPLYING);
            log.warn("AI回复生成失败: commentId={}, error={}",
                    commentId, replyResult.getErrorMessage());
            if (updated) {
                if(!replyResult.isImageRequest()&&!imageRequest)notifyRelated(comment);
                notifier.sendApprovalFallback(comment);
            }
            return true;
        }

        try {
            Comments aiReply = AiReplyGenerator.buildAiReply(
                    comment,
                    replyResult.getReplyContent());
            if (!commentService.completeAiReply(commentId, aiReply)) {
                log.info("AI回复结果已过期，取消保存AI回复: commentId={}", commentId);
                return true;
            }
            notifyRelated(comment);
            notifier.sendApprovedAndReplied(
                    comment,
                    aiReply,
                    replyResult.getReplyContent());
        } catch (Exception saveException) {
            boolean updated = updateCommentStatus(
                    commentId,
                    CommentAuditStatus.AI_REPLY_FAILED,
                    manualPrefix + diagnostics.failureMessage(
                            "自动回复保存",
                            new AiProviderException(
                                    "AI_REPLY_SAVE_FAILED",
                                    diagnostics.safeExceptionMessage(saveException))),
                    CommentAuditStatus.AI_REPLYING);
            if (updated) {
                notifier.sendApprovalFallback(comment);
            }
            log.error("AI回复保存失败: commentId={}",
                    commentId,
                    saveException);
            return true;
        }
        log.info("AI回复生成并保存成功: commentId={}", commentId);
        return true;
    }

    private void notifyRelated(Comments comment) {
        if (comment.getParentId() == null || comment.getParentId() == -1) {
            if (!isBlogger(comment)) notifier.sendToBlogger(comment);
        } else {
            notifier.sendToParentAuthor(comment);
        }
    }

    /**
     * 更新评论状态
     * 更新is_visible字段控制可见性，将详细审核状态存储在ip字段中
     * 格式：原IP|拒绝原因|状态码（审核拒绝时）或 原IP||状态码（其他状态）
     */
    private boolean updateCommentStatus(Integer commentId,
                                        CommentAuditStatus auditStatus,
                                        String remark,
                                        CommentAuditStatus... expectedStatuses) {
        boolean updated = commentService.transitionAuditStatus(
                commentId,
                auditStatus,
                remark,
                expectedStatuses);
        if (updated) {
            log.info("更新评论状态: commentId={}, auditStatus={}, detailCode={}",
                    commentId, auditStatus.getDesc(), auditStatus.getDetailCode());
        }
        return updated;
    }

    private boolean isAiProcessable(CommentAuditStatus status) {
        return status == CommentAuditStatus.PENDING
                || status == CommentAuditStatus.AUDIT_FAILED
                || status == CommentAuditStatus.AI_REPLY_FAILED
                || status == CommentAuditStatus.AI_REPLY_PENDING;
    }
}
