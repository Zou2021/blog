package com.zou.blog.service.support;

import com.zou.blog.model.domain.Comments;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 失败评论要不要继续重试。
 *
 * <p>定时任务原本对所有 AI 失败的评论无限重试，每 30 分钟一轮：实测 commentId=2214
 * 与 2507 各重试了 312 次、持续约 6.5 天。在上游模型单次要几十秒的前提下，每次重试
 * 都要占一个线程近百秒，纯属空转。</p>
 *
 * <p>两条止损线，都不需要新增字段：</p>
 * <ul>
 *   <li>错误码本身表明重试没有意义的（图片超限、地址非法），直接不再重试；</li>
 *   <li>其余的按评论发表时间算窗口——超过窗口仍未成功就交给人工。用 create_time
 *       而不是 update_time，因为后者每次重试都会被刷新，永远追不上。</li>
 * </ul>
 */
public final class AiCommentRetryPolicy {

    /**
     * 重试也不会变的错误：图片就是那么大、地址就是不合法。
     * 模型拿不准（置信度不到门槛）也算：那是交给人判断，不是临时故障，重问到它有把握为止等于没交人工。
     */
    private static final Set<String> PERMANENT_ERROR_CODES =
            Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
                    "COMMENT_AI_LOW_CONFIDENCE",
                    "ZXFHQ_IMAGE_TOO_LARGE",
                    "ZXFHQ_IMAGE_URL_INVALID",
                    "ZXFHQ_IMAGE_URL_UNTRUSTED",
                    "ZXFHQ_IMAGE_UNSUPPORTED",
                    "ZXFHQ_IMAGE_DECODE_FAILED")));

    /** 超时、5xx 这类可能自愈的错误，给 24 小时窗口。 */
    public static final long DEFAULT_RETRY_WINDOW_MILLIS = 24L * 60 * 60 * 1000;

    private AiCommentRetryPolicy() {
    }

    public static boolean isPermanentFailure(String reason) {
        if (reason == null || reason.isEmpty()) {
            return false;
        }
        String upper = reason.toUpperCase(Locale.ROOT);
        for (String code : PERMANENT_ERROR_CODES) {
            if (upper.contains(code)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isOutsideRetryWindow(Comments comment, long windowMillis, Date now) {
        if (comment == null || comment.getCreateTime() == null) {
            return false;
        }
        Date reference = now == null ? new Date() : now;
        return reference.getTime() - comment.getCreateTime().getTime() > windowMillis;
    }

    /** 是否该停止重试、转人工。 */
    public static boolean shouldGiveUp(Comments comment, String reason, Date now) {
        return isPermanentFailure(reason)
                || isOutsideRetryWindow(comment, DEFAULT_RETRY_WINDOW_MILLIS, now);
    }

    /** 给博主看的放弃原因。 */
    public static String describeGiveUp(Comments comment, String reason, Date now) {
        if (isPermanentFailure(reason)) {
            return "该错误重试无效：" + reason;
        }
        if (isOutsideRetryWindow(comment, DEFAULT_RETRY_WINDOW_MILLIS, now)) {
            return "重试超过 24 小时仍未成功：" + (reason == null ? "未知原因" : reason);
        }
        return reason == null ? "未知原因" : reason;
    }
}
