package com.zou.blog.util;

import cn.hutool.crypto.SecureUtil;
import org.junit.jupiter.api.Test;
import java.util.Collections;
import static org.junit.jupiter.api.Assertions.*;

class PasswordHashUtilTest {
    @Test
    void rejectsAppendedSuffixesBeyondTheBcryptByteLimit() {
        String maximum = String.join("", Collections.nCopies(72, "a"));
        String hash = PasswordHashUtil.encode(maximum);
        assertTrue(PasswordHashUtil.matches(maximum, hash));
        assertFalse(PasswordHashUtil.matches(maximum + "different", hash));
        assertThrows(IllegalArgumentException.class, () -> PasswordHashUtil.encode(maximum + "b"));
    }

    @Test
    void limitsUtf8BytesRatherThanJavaCharacters() {
        String maximum = String.join("", Collections.nCopies(24, "密"));
        assertTrue(PasswordHashUtil.isSupportedPassword(maximum));
        assertFalse(PasswordHashUtil.isSupportedPassword(maximum + "码"));
        assertThrows(IllegalArgumentException.class, () -> PasswordHashUtil.encode(maximum + "码"));
    }

    @Test
    void legacyHashesRemainUsableForMigration() {
        assertTrue(PasswordHashUtil.matches("legacy-password", SecureUtil.md5("legacy-password")));
        assertFalse(PasswordHashUtil.matches(null, "anything"));
        assertFalse(PasswordHashUtil.matches("", "anything"));
    }
}
