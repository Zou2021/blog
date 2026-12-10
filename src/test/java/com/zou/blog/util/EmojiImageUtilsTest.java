package com.zou.blog.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmojiImageUtilsTest {

    @BeforeEach
    @AfterEach
    void clearCache() {
        EmojiImageUtils.clearCache();
    }

    @Test
    void packagedEmojiLoadsThroughClasspathStream() {
        assertThat(EmojiImageUtils.convertEmojiToBase64("aixin"))
                .startsWith("data:image/png;base64,");
        assertThat(EmojiImageUtils.getCachedEmojiCount()).isEqualTo(1);
    }

    @Test
    void explicitPreloadCoversTheCompleteEmojiCatalog() {
        EmojiImageUtils.preloadAllEmojis();

        assertThat(EmojiImageUtils.getCachedEmojiCount()).isEqualTo(128);
    }
}
