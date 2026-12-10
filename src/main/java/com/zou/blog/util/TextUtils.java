package com.zou.blog.util;

/**
 * 字符串判空的统一入口。
 *
 * <p>抽出前 blog 里有四个类各自写了一份逐字节相同的私有 isBlank，chat 里另有三份。
 * 两个模块之间没有依赖关系，因此各留一份实现，模块内部不再重复。</p>
 */
public final class TextUtils {

    private TextUtils() {
    }

    /** null、空串、以及只含空白字符的串都视为空。 */
    public static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /** isBlank 的反义，便于在条件里正读。 */
    public static boolean isNotBlank(String value) {
        return !isBlank(value);
    }
}
