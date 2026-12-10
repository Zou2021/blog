package com.zou.blog.util;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 访客评论里的邮箱与 QQ 号规范化。
 *
 * <p>页面按 QQ 号自动拼 {@code <QQ>@qq.com}，但不少访客直接把完整邮箱填进 QQ 框，
 * 于是库里出现 {@code 123@qq.com@qq.com}，回复通知每次都以
 * 「Domain contains illegal character」发送失败（2026-07 至 09 月共 17 条）。</p>
 */
public final class CommentEmail {

    private static final String QQ_SUFFIX = "@qq.com";
    private static final int MAX_LENGTH = 254;
    private static final Pattern PLAUSIBLE = Pattern.compile(
            "[A-Za-z0-9._%+\\-]{1,64}@[A-Za-z0-9](?:[A-Za-z0-9\\-]{0,61}[A-Za-z0-9])?"
                    + "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9\\-]{0,61}[A-Za-z0-9])?)+");

    private CommentEmail() {
    }

    /**
     * @return 可以投递的邮箱；明显不合法的返回 null（不发通知，但评论照常保存）
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String email = raw.trim();
        while (email.toLowerCase(Locale.ROOT).endsWith(QQ_SUFFIX + QQ_SUFFIX)) {
            email = email.substring(0, email.length() - QQ_SUFFIX.length());
        }
        if (email.isEmpty() || email.length() > MAX_LENGTH || !PLAUSIBLE.matcher(email).matches()) {
            return null;
        }
        return email;
    }

    /** QQ 框里填了 {@code 123@qq.com} 时取回 {@code 123}。 */
    public static String normalizeQq(String raw) {
        if (raw == null) {
            return null;
        }
        String qq = raw.trim();
        if (qq.toLowerCase(Locale.ROOT).endsWith(QQ_SUFFIX)) {
            qq = qq.substring(0, qq.length() - QQ_SUFFIX.length());
        }
        return qq;
    }
}
