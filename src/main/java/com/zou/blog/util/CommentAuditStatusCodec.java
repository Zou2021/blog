package com.zou.blog.util;

import com.zou.blog.model.enums.CommentAuditStatus;
import org.springframework.util.StringUtils;

import java.util.Objects;

/**
 * 兼容现有 article_comments.ip 字段中的审核状态编码。
 *
 * <p>历史格式为：原始IP|原因|详细状态码。所有读写都集中在这里，
 * 避免可见状态和详细审核状态出现分歧。</p>
 */
public final class CommentAuditStatusCodec {

    private static final String SEPARATOR = "|";
    /**
     * 「已停止重试、转人工」的标记，写在原因前面，状态码不变：后台/前台按状态码走的展示分支都不用改，
     * 定时任务据此跳过，不再每 30 分钟把同一条评论重新“发现”一遍（查文章、渲染邮件、再被幂等跳过）。
     */
    public static final String MANUAL_REPLY_PREFIX = "[补回复] ";

    public static final String HANDED_OFF_PREFIX = "[已转人工] ";

    private CommentAuditStatusCodec() {
    }

    public static boolean isHandedOff(String storedIp) {
        String reason = extractReason(storedIp);
        return reason != null && reason.startsWith(HANDED_OFF_PREFIX);
    }

    /** 保留原 IP 与原因，只在原因前加标记；已标记的原样返回。 */
    public static String markHandedOff(String storedIp, CommentAuditStatus status) {
        if (isHandedOff(storedIp)) {
            return storedIp;
        }
        String reason = extractReason(storedIp);
        return encode(storedIp, status, HANDED_OFF_PREFIX + (reason == null ? "" : reason));
    }

    public static String encode(String storedIp,
                                CommentAuditStatus status,
                                String reason) {
        Objects.requireNonNull(status, "status must not be null");

        String originalIp = extractOriginalIp(storedIp);
        String normalizedReason = (requiresReason(status) || status==CommentAuditStatus.AI_REPLYING&&reason!=null&&reason.startsWith(MANUAL_REPLY_PREFIX)) && StringUtils.hasText(reason)
                ? reason.replace(SEPARATOR, " ").trim()
                : "";

        return originalIp
                + SEPARATOR
                + normalizedReason
                + SEPARATOR
                + status.getDetailCode();
    }

    public static CommentAuditStatus decode(String storedIp, Integer isVisible) {
        if (StringUtils.hasText(storedIp)) {
            String[] parts = storedIp.split("\\|", -1);
            if (parts.length >= 3) {
                try {
                    CommentAuditStatus status = CommentAuditStatus.getByDetailCode(
                            Integer.parseInt(parts[parts.length - 1]));
                    if (status != null) {
                        return resolveLegacyVisibilityConflict(status, isVisible);
                    }
                } catch (NumberFormatException ignored) {
                    // 兼容历史脏数据，继续使用可见状态兜底。
                }
            } else if (parts.length == 2) {
                return Objects.equals(
                        isVisible,
                        CommentAuditStatus.APPROVED.getCode())
                        ? CommentAuditStatus.APPROVED
                        : CommentAuditStatus.REJECTED;
            }
        }

        return Objects.equals(isVisible, CommentAuditStatus.APPROVED.getCode())
                ? CommentAuditStatus.APPROVED
                : CommentAuditStatus.PENDING;
    }

    private static CommentAuditStatus resolveLegacyVisibilityConflict(
            CommentAuditStatus encodedStatus,
            Integer isVisible) {
        if (isVisible == null
                || Objects.equals(
                isVisible,
                visibilityForStorage(encodedStatus))) {
            return encodedStatus;
        }

        // 旧版后台只更新 is_visible，没有同步详细状态。两者冲突说明最后一次
        // 操作来自人工审核，应以管理员设置的可见性为准，避免AI再次覆盖。
        return Objects.equals(
                isVisible,
                CommentAuditStatus.APPROVED.getCode())
                ? CommentAuditStatus.APPROVED
                : CommentAuditStatus.REJECTED;
    }

    public static String extractReason(String storedIp) {
        if (!StringUtils.hasText(storedIp)) {
            return null;
        }

        String[] parts = storedIp.split("\\|", -1);
        if (parts.length < 2) {
            return null;
        }

        int reasonEnd = parts.length >= 3 ? parts.length - 1 : parts.length;
        StringBuilder reason = new StringBuilder();
        for (int i = 1; i < reasonEnd; i++) {
            if (reason.length() > 0) {
                reason.append(SEPARATOR);
            }
            reason.append(parts[i]);
        }
        String value = reason.toString().trim();
        return StringUtils.hasText(value) ? value : null;
    }

    public static Integer visibilityForStorage(CommentAuditStatus status) {
        Objects.requireNonNull(status, "status must not be null");
        if (status == CommentAuditStatus.AI_REPLYING
                || status == CommentAuditStatus.AI_REPLY_FAILED) {
            return CommentAuditStatus.APPROVED.getCode();
        }
        return status.getCode();
    }

    private static boolean requiresReason(CommentAuditStatus status) {
        return status == CommentAuditStatus.REJECTED
                || status == CommentAuditStatus.AUDIT_FAILED
                || status == CommentAuditStatus.AI_REPLY_FAILED;
    }

    private static String extractOriginalIp(String storedIp) {
        if (!StringUtils.hasText(storedIp)) {
            return "";
        }
        int separatorIndex = storedIp.indexOf(SEPARATOR);
        return separatorIndex >= 0 ? storedIp.substring(0, separatorIndex) : storedIp;
    }
}
