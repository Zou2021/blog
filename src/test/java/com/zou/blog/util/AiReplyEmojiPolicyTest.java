package com.zou.blog.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiReplyEmojiPolicyTest {

    @Test
    void readerEmojiIsRemovedFromReplyCandidates() {
        Set<String> available = new LinkedHashSet<>(
                Arrays.asList("sunglasses", "smile", "thumbs_up"));
        Set<String> reader = Collections.singleton("sunglasses");

        Set<String> candidates = AiReplyEmojiPolicy.excludeReaderEmojis(
                available, reader);

        assertFalse(candidates.contains("sunglasses"));
        assertTrue(candidates.contains("smile"));
        assertTrue(candidates.contains("thumbs_up"));
        assertEquals(3, available.size(), "不能修改全局可用表情集合");
    }

    @Test
    void readerEmojiIsRejectedEvenWhenItExistsGlobally() {
        String error = AiReplyEmojiPolicy.validateSelection(
                Collections.singletonList("sunglasses"),
                new LinkedHashSet<>(Arrays.asList("sunglasses", "smile")),
                Collections.singleton("sunglasses"),
                2);

        assertEquals("不能复用当前评论中的表情：sunglasses", error);
    }

    @Test
    void differentAvailableEmojiRemainsValid() {
        String error = AiReplyEmojiPolicy.validateSelection(
                Collections.singletonList("smile"),
                new LinkedHashSet<>(Arrays.asList("sunglasses", "smile")),
                Collections.singleton("sunglasses"),
                2);

        assertNull(error);
    }

    @Test
    void unknownEmojiIsStillRejected() {
        String error = AiReplyEmojiPolicy.validateSelection(
                Collections.singletonList("missing"),
                Collections.singleton("smile"),
                Collections.emptySet(),
                2);

        assertEquals("使用了不存在的自定义表情：missing", error);
    }
}
