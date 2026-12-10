package com.zou.blog.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.AiCommentService;
import com.zou.blog.service.AiCommentTaskService;
import com.zou.blog.util.CommentAuditStatusCodec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import com.zou.blog.service.support.AiCommentRetryPolicy;
import java.util.Date;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

/**
 * AI评论处理任务服务实现类
 *
 * @author: AI Assistant
 * @date: 2026/03/19
 */
@Slf4j
@Service
public class AiCommentTaskServiceImpl implements AiCommentTaskService {

    @Resource
    private AiCommentService aiCommentService;

    @Resource
    private AiCommentProperties aiCommentProperties;

    @Resource
    private CommentsMapper commentsMapper;

    @Resource(name = "batchTaskExecutor")
    private Executor batchTaskExecutor;

    private final Set<Integer> submitted = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** 每页只读取状态解码需要的字段，避免积压时一次性加载全表。 */
    private static final int CANDIDATE_PAGE_SIZE = 500;

    /** 单轮最多提交的真实待处理任务数，剩余任务由下一轮继续处理。 */
    private static final int MAX_PROCESS_COMMENTS = 500;

    /**
     * 异步处理评论审核和回复
     */
    @Override
    @Async("taskExecutor")
    public void asyncProcessComment(Integer commentId) {
        log.info("开始异步处理评论: commentId={}", commentId);

        try {
            // 重试机制：最多重试3次
            int maxRetries = 3;
            boolean success = false;
            for (int i = 0; i < maxRetries; i++) {
                success = aiCommentService.processComment(commentId);
                if (success) {
                    log.info("评论异步处理完成: commentId={}", commentId);
                    break;
                } else {
                    log.warn("评论处理失败，尝试重试: commentId={}, attempt={}/{}", commentId, i + 1, maxRetries);
                }
            }

            if (!success) {
                log.error("评论异步处理失败，已重试{}次: commentId={}", maxRetries, commentId);
            }
        } catch (Exception e) {
            log.error("评论异步处理时发生异常: commentId={}", commentId, e);
        }
    }

    /**
     * 批量异步处理评论
     */
    @Override
    public void asyncProcessComments(List<Integer> commentIds) {
        if (commentIds == null || commentIds.isEmpty()) {
            return;
        }

        log.info("开始批量异步处理评论，数量: {}", commentIds.size());

        for (Integer commentId : commentIds) {
            if (commentId == null || !submitted.add(commentId)) continue;
            try {
                batchTaskExecutor.execute(() -> {
                    try { aiCommentService.processComment(commentId); }
                    catch (Exception error) { log.error("后台处理评论失败: commentId={}", commentId, error); }
                    finally { submitted.remove(commentId); }
                });
            } catch (java.util.concurrent.RejectedExecutionException busy) {
                submitted.remove(commentId);
                // The durable comment status is unchanged. The existing periodic scan retries admission.
                log.warn("后台队列繁忙，评论保留待处理状态: commentId={}", commentId);
            }
        }
        log.info("批量评论已提交后台队列");
    }

    /**
     * 处理待审核队列中的所有评论
     */
    @Override
    public void processPendingComments() {
        List<Comments> pendingComments = findCommentsByAuditStatuses(
                CommentAuditStatus.PENDING, CommentAuditStatus.AI_REPLY_PENDING);

        if (pendingComments.isEmpty()) {
            log.info("没有待审核的评论");
            return;
        }

        log.info("开始处理待审核评论，数量: {}", pendingComments.size());

        // 批量异步处理
        List<Integer> commentIds = pendingComments.stream()
                .map(Comments::getId)
                .collect(Collectors.toList());

        asyncProcessComments(commentIds);
    }

    /**
     * 重新处理失败的评论
     */
    @Override
    public void reprocessFailedComments() {
        List<Comments> failedComments = findCommentsByAuditStatuses(
                CommentAuditStatus.AUDIT_FAILED,
                CommentAuditStatus.AI_REPLY_FAILED);

        if (failedComments.isEmpty()) {
            log.info("没有需要重新处理的评论");
            return;
        }

        // 分流：还值得重试的继续排队；重试无意义或已超窗口的转人工，并提醒博主。
        Date now = new Date();
        List<Integer> commentIds = new ArrayList<>();
        List<Comments> giveUp = new ArrayList<>();
        for (Comments comment : failedComments) {
            String reason = CommentAuditStatusCodec.extractReason(comment.getIp());
            Comments parent=comment.getParentId()!=null&&comment.getParentId()>0?commentsMapper.selectById(comment.getParentId()):null;
            boolean required=com.zou.blog.service.impl.aicomment.CommentReplyPolicy.mustReply(comment,parent);
            if (AiCommentRetryPolicy.isPermanentFailure(reason) || !required&&AiCommentRetryPolicy.isOutsideRetryWindow(comment,AiCommentRetryPolicy.DEFAULT_RETRY_WINDOW_MILLIS,now)) {
                giveUp.add(comment);
            } else {
                commentIds.add(comment.getId());
            }
        }

        if (!giveUp.isEmpty()) {
            log.info("停止重试并转人工的评论: {}", giveUp.stream()
                    .map(Comments::getId).collect(Collectors.toList()));
            for (Comments comment : giveUp) {
                String reason = CommentAuditStatusCodec.extractReason(comment.getIp());
                // 邮件按幂等键去重，同一条评论只会真正投递一次
                aiCommentService.notifyBloggerAiGaveUp(
                        comment.getId(),
                        AiCommentRetryPolicy.describeGiveUp(comment, reason, now));
                markHandedOff(comment);
            }
        }

        if (commentIds.isEmpty()) {
            log.info("失败评论均已转人工，本轮无需重试");
            return;
        }
        log.info("开始重新处理失败的评论，数量: {}", commentIds.size());
        asyncProcessComments(commentIds);
    }

    /**
     * 转人工后在原因前打标记（状态码不变），下一轮扫描直接跳过；博主在后台处理后状态会变，标记随之作废。
     * 之前没有这一步：同一条评论每 30 分钟被重新发现一次，查文章、渲染邮件、再被幂等跳过，日志每天多 200 行。
     */
    private void markHandedOff(Comments comment) {
        CommentAuditStatus status = CommentAuditStatusCodec.decode(comment.getIp(), comment.getIsVisible());
        String marked = CommentAuditStatusCodec.markHandedOff(comment.getIp(), status);
        if (marked.equals(comment.getIp())) {
            return;
        }
        UpdateWrapper<Comments> update = new UpdateWrapper<>();
        update.eq("id", comment.getId())
                .eq("ip", comment.getIp())
                .set("ip", marked);
        commentsMapper.update(null, update);
    }

    /**
     * 获取待处理评论数量
     */
    @Override
    public long getPendingCount() {
        return countCommentsByAuditStatuses(CommentAuditStatus.PENDING, CommentAuditStatus.AI_REPLY_PENDING);
    }

    /**
     * 获取处理失败评论数量
     */
    @Override
    public long getFailedCount() {
        return countCommentsByAuditStatuses(
                CommentAuditStatus.AUDIT_FAILED,
                CommentAuditStatus.AI_REPLY_FAILED);
    }

    private List<Comments> findCommentsByAuditStatuses(CommentAuditStatus... statuses) {
        List<Comments> matches = new ArrayList<>();
        scanCommentsByAuditStatuses(matches, MAX_PROCESS_COMMENTS, Arrays.asList(queueKind(statuses), 3), statuses);
        return matches;
    }

    private long countCommentsByAuditStatuses(CommentAuditStatus... statuses) {
        return commentsMapper.countAuditTasks(queueKind(statuses))
                + scanCommentsByAuditStatuses(null, Long.MAX_VALUE, java.util.Collections.singletonList(3), statuses);
    }

    private int queueKind(CommentAuditStatus[] statuses) {
        return statuses[0] == CommentAuditStatus.PENDING ? 1 : 2;
    }

    /**
     * 按主键游标分页扫描候选记录，再使用统一的兼容编解码器判断详细状态。
     *
     * <p>详细状态兼容存储在 ip 字段中，不能只凭 is_visible 精确判断。必须先
     * 分页再解码，而不能先 LIMIT 后解码，否则前一页的历史 APPROVED/REJECTED
     * 记录会永久挡住后面的待处理任务。计数场景不设匹配上限，处理场景只在
     * 找到足量真实任务后停止。</p>
     */
    private long scanCommentsByAuditStatuses(
            List<Comments> matches,
            long matchLimit,
            java.util.Collection<Integer> queueKinds,
            CommentAuditStatus... statuses) {
        Set<CommentAuditStatus> expectedStatuses = new HashSet<>(Arrays.asList(statuses));
        long matchCount = 0L;
        Integer afterId = null;
        while (true) {
            List<Comments> candidates = commentsMapper.selectAuditTaskCandidates(
                    queueKinds,
                    afterId,
                    CANDIDATE_PAGE_SIZE);
            if (candidates == null || candidates.isEmpty()) {
                return matchCount;
            }

            for (Comments comment : candidates) {
                if (!expectedStatuses.contains(CommentAuditStatusCodec.decode(
                        comment.getIp(),
                        comment.getIsVisible()))) {
                    continue;
                }
                // 已转人工的失败评论不再是任务
                if (CommentAuditStatusCodec.isHandedOff(comment.getIp())) {
                    continue;
                }

                matchCount++;
                if (matches != null) {
                    matches.add(comment);
                }
                if (matchCount >= matchLimit) {
                    return matchCount;
                }
            }

            if (candidates.size() < CANDIDATE_PAGE_SIZE) {
                return matchCount;
            }

            Integer nextAfterId = candidates.get(candidates.size() - 1).getId();
            if (nextAfterId == null || nextAfterId.equals(afterId)) {
                throw new IllegalStateException(
                        "AI comment task candidate page did not advance its id cursor");
            }
            afterId = nextAfterId;
        }
    }
}
