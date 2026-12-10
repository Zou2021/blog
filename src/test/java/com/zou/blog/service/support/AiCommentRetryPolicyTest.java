package com.zou.blog.service.support;

import com.zou.blog.model.domain.Comments;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 失败评论的止损策略。
 *
 * <p>无限重试的代价：实测 commentId=2214 与 2507 各重试 312 次、持续 6.5 天，
 * 而上游模型单次要几十秒，每轮都白占一个线程近百秒。</p>
 */
class AiCommentRetryPolicyTest {

    private static Comments commentCreatedHoursAgo(int hours) {
        Comments c = new Comments();
        c.setId(1);
        c.setCreateTime(new Date(System.currentTimeMillis() - hours * 3600_000L));
        return c;
    }

    @Test
    void errorsThatRetryingCannotFixStopImmediately() {
        String reason = "图片自动回复失败 [ZXFHQ_IMAGE_TOO_LARGE]：单张图片超过 20 MiB";
        assertTrue(AiCommentRetryPolicy.isPermanentFailure(reason));
        // 刚发的评论也不该再重试——图片不会自己变小
        assertTrue(AiCommentRetryPolicy.shouldGiveUp(
                commentCreatedHoursAgo(0), reason, new Date()));
    }

    @Test
    void lowConfidenceVerdictsWaitForTheBloggerInsteadOfBeingReRolled() {
        // 定时任务每 30 分钟重审一次：不停下来的话，模型哪次「有把握」了就会替博主做决定
        String reason = "文字留言审核失败 [COMMENT_AI_LOW_CONFIDENCE]：模型判定通过，但置信度 0.62 低于门槛 0.70，交人工审核；模型=gpt-6-luna";
        assertTrue(AiCommentRetryPolicy.shouldGiveUp(commentCreatedHoursAgo(0), reason, new Date()));
        // 格式不对仍值得再问一次
        assertFalse(AiCommentRetryPolicy.shouldGiveUp(commentCreatedHoursAgo(0),
                "文字留言审核失败 [COMMENT_AI_OUTPUT_INVALID]：文字审核未返回JSON结果；模型=gpt-6-luna", new Date()));
    }

    @Test
    void transientErrorsKeepRetryingInsideTheWindow() {
        String reason = "COMMENT_AI_TIMEOUT：请求超过 30000ms";
        assertFalse(AiCommentRetryPolicy.isPermanentFailure(reason));
        assertFalse(AiCommentRetryPolicy.shouldGiveUp(
                commentCreatedHoursAgo(2), reason, new Date()),
                "两小时内的超时还值得重试");
    }

    @Test
    void transientErrorsGiveUpAfterTheWindow() {
        String reason = "COMMENT_AI_TIMEOUT：请求超过 30000ms";
        assertTrue(AiCommentRetryPolicy.shouldGiveUp(
                commentCreatedHoursAgo(30), reason, new Date()),
                "超过 24 小时应转人工");
    }

    @Test
    void windowIsMeasuredFromCreateTimeNotLastRetry() {
        // update_time 每次重试都会刷新，用它算窗口永远追不上；这里用 create_time
        Comments old = commentCreatedHoursAgo(200);
        old.setUpdateTime(new Date());
        assertTrue(AiCommentRetryPolicy.isOutsideRetryWindow(
                old, AiCommentRetryPolicy.DEFAULT_RETRY_WINDOW_MILLIS, new Date()));
    }

    @Test
    void missingFieldsNeverCauseAnAccidentalGiveUp() {
        assertFalse(AiCommentRetryPolicy.isPermanentFailure(null));
        assertFalse(AiCommentRetryPolicy.isPermanentFailure(""));
        assertFalse(AiCommentRetryPolicy.isOutsideRetryWindow(
                new Comments(), AiCommentRetryPolicy.DEFAULT_RETRY_WINDOW_MILLIS, new Date()));
    }

    @Test
    void giveUpReasonTellsTheBloggerWhichLineWasCrossed() {
        String permanent = "[ZXFHQ_IMAGE_TOO_LARGE]：单张图片超过 20 MiB";
        assertTrue(AiCommentRetryPolicy.describeGiveUp(
                commentCreatedHoursAgo(1), permanent, new Date()).contains("重试无效"));
        assertTrue(AiCommentRetryPolicy.describeGiveUp(
                commentCreatedHoursAgo(30), "COMMENT_AI_TIMEOUT", new Date()).contains("24 小时"));
    }
}
