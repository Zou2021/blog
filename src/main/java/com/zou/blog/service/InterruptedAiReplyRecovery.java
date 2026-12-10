package com.zou.blog.service;

import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.util.CommentAuditStatusCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;
import java.util.Date;
import java.util.List;

/** Recovery for the deployment's single JVM, without issuing AI or mail requests. */
@Component
public class InterruptedAiReplyRecovery implements ApplicationRunner {
    private static final int PAGE_SIZE = 500;
    private static final Logger log = LoggerFactory.getLogger(InterruptedAiReplyRecovery.class);
    private final CommentsMapper commentsMapper;
    private final CommentService commentService;
    private final Date processStartedBefore;

    @Autowired
    public InterruptedAiReplyRecovery(CommentsMapper commentsMapper, CommentService commentService) {
        this(commentsMapper, commentService, ManagementFactory.getRuntimeMXBean().getStartTime());
    }

    InterruptedAiReplyRecovery(CommentsMapper commentsMapper, CommentService commentService, long processStartedAt) {
        this.commentsMapper = commentsMapper;
        this.commentService = commentService;
        // MySQL DATETIME stores seconds: never mistake this process's first second for an old task.
        this.processStartedBefore = new Date(processStartedAt / 1000 * 1000);
    }

    @Override
    public void run(ApplicationArguments arguments) {
        try {
            int recovered = recover();
            if (recovered > 0) log.info("已恢复上次进程中断的AI回复任务，等待现有重试队列处理: count={}", recovered);
        } catch (RuntimeException exception) {
            // A recovery read failure must not prevent a healthy website from starting.
            log.error("恢复旧AI回复任务失败，保留原记录", exception);
        }
    }

    int recover() {
        Integer afterId = null;
        int recovered = 0;
        while (true) {
            List<Comments> candidates = commentsMapper.selectInterruptedAiReplyCandidates(processStartedBefore, afterId, PAGE_SIZE);
            if (candidates == null || candidates.isEmpty()) return recovered;
            for (Comments candidate : candidates) {
                if (CommentAuditStatusCodec.decode(candidate.getIp(), candidate.getIsVisible()) == CommentAuditStatus.AI_REPLYING
                        && commentService.recoverInterruptedAiReply(candidate.getId(), processStartedBefore)) {
                    recovered++;
                }
            }
            if (candidates.size() < PAGE_SIZE) return recovered;
            Integer next = candidates.get(candidates.size() - 1).getId();
            if (next == null || (afterId != null && next <= afterId)) {
                throw new IllegalStateException("AI reply recovery cursor did not advance");
            }
            afterId = next;
        }
    }
}
