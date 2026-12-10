package com.zou.blog.task;

import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.service.AiCommentTaskService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * AI评论处理定时任务
 * 定期处理待审核的评论和重新处理失败的评论
 *
 * @author: AI Assistant
 * @date: 2026/03/19
 */
@Slf4j
@Component
public class AiCommentScheduledTask {

    @Resource
    private AiCommentTaskService aiCommentTaskService;

    @Resource
    private AiCommentProperties aiCommentProperties;

    /**
     * 每分钟恢复待审核和已通过的待回复队列
     */
    @Scheduled(fixedDelay = 60 * 1000)
    public void processPendingComments() {
        try {
            aiCommentTaskService.processPendingComments();
        } catch (Exception e) {
            log.error("定时处理待审核评论时发生错误", e);
        }
    }

    /**
     * 每分钟重新处理已结束且失败的任务；进行中的任务不会重复执行
     */
    @Scheduled(fixedDelay = 60 * 1000)
    public void reprocessFailedComments() {
        try {
            aiCommentTaskService.reprocessFailedComments();
        } catch (Exception e) {
            log.error("定时重新处理失败评论时发生错误", e);
        }
    }
}
