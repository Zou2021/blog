package com.zou.blog.service;

/**
 * AI评论处理任务服务接口
 * 用于异步处理评论审核和回复
 *
 * @author: AI Assistant
 * @date: 2026/03/19
 */
public interface AiCommentTaskService {

    /**
     * 异步处理评论审核和回复
     *
     * @param commentId 评论ID
     */
    void asyncProcessComment(Integer commentId);

    /**
     * 批量提交后台处理，立即返回；排队失败的记录由持久状态与定时扫描恢复
     *
     * @param commentIds 评论ID列表
     */
    void asyncProcessComments(java.util.List<Integer> commentIds);

    /**
     * 处理待审核队列中的所有评论
     */
    void processPendingComments();

    /**
     * 重新处理失败的评论
     */
    void reprocessFailedComments();

    /**
     * 获取待处理评论数量
     *
     * @return 待处理数量
     */
    long getPendingCount();

    /**
     * 获取处理失败评论数量
     *
     * @return 失败数量
     */
    long getFailedCount();
}
