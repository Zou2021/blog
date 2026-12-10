package com.zou.blog.util;

import cn.hutool.crypto.SecureUtil;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.nio.charset.StandardCharsets;

public final class PasswordHashUtil {
    private static final BCryptPasswordEncoder BCRYPT = new BCryptPasswordEncoder();

    private PasswordHashUtil() {
    }

    public static String encode(String rawPassword) {
        if (!isSupportedPassword(rawPassword)) {
            throw new IllegalArgumentException("密码不能为空且不能超过72个UTF-8字节");
        }
        return BCRYPT.encode(rawPassword);
    }

    public static boolean matches(String rawPassword, String storedPassword) {
        if (!isSupportedPassword(rawPassword) || storedPassword == null) {
            return false;
        }
        if (isBcrypt(storedPassword)) {
            return BCRYPT.matches(rawPassword, storedPassword);
        }
        return SecureUtil.md5(rawPassword).equalsIgnoreCase(storedPassword);
    }

    public static boolean needsUpgrade(String storedPassword) {
        return !isBcrypt(storedPassword);
    }

    public static boolean isSupportedPassword(String rawPassword) {
        return rawPassword != null && !rawPassword.isEmpty()
                && rawPassword.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private static boolean isBcrypt(String value) {
        return value != null
                && (value.startsWith("$2a$") || value.startsWith("$2b$") || value.startsWith("$2y$"));
    }
}
