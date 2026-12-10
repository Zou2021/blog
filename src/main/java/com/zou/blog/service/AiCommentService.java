package com.zou.blog.service;

import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiCommentAuditResult;
import com.zou.blog.model.dto.AiReplyResult;

/**
 * AI评论审核与回复服务接口
 *
 * @author: AI Assistant
 * @date: 2026/03/19
 */
public interface AiCommentService {

    /**
     * 审核评论内容
     *
     * @param comment 评论对象
     * @return 审核结果
     */
    AiCommentAuditResult auditComment(Comments comment);

    /**
     * 批量审核评论
     *
     * @param comments 评论列表
     * @return 审核结果列表
     */
    java.util.List<AiCommentAuditResult> auditComments(java.util.List<Comments> comments);

    /**
     * 生成AI回复
     *
     * @param originalComment 原始评论
     * @param articleTitle    文章标题
     * @param articleContent  文章内容
     * @return 回复结果
     */
    AiReplyResult generateReply(Comments originalComment, String articleTitle, String articleContent);

    /**
     * 生成AI回复（简化版，无需文章内容）
     *
     * @param originalComment 原始评论
     * @return 回复结果
     */
    AiReplyResult generateReply(Comments originalComment);

    /**
     * 处理评论审核和回复完整流程
     *
     * @param commentId 评论ID
     * @return 处理是否成功
     */
    boolean processComment(Integer commentId);

    /**
     * 重新处理审核失败的评论
     *
     * @param commentId 评论ID
     * @return 处理是否成功
     */
    boolean reprocessFailedComment(Integer commentId);

    /**
     * 检查服务是否可用
     *
     * @return 服务状态
     */
    /**
     * AI 已放弃重试，提醒博主手动处理。
     *
     * <p>邮件按幂等键去重，同一条评论重复调用只会真正投递一次。</p>
     */
    void notifyBloggerAiGaveUp(Integer commentId, String reason);

    /**
     * 后台人工通过评论后，补发一封"审核通过"通知给评论作者。
     *
     * <p>AI 审核重试耗尽失败时不会给作者发信（那时还不知道结论），
     * 结论由博主手动给出，通知也就顺延到这里补发。博主和 AI 自己的内容不发。</p>
     */
    void notifySubmitterAfterManualApproval(Integer commentId);

    boolean isServiceAvailable();
}
