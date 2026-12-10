package com.zou.blog.util;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * AI 回复表情选择策略。
 *
 * <p>读者在当前评论中使用过的表情只用于帮助模型理解语气，不能再作为
 * AI 回复的候选表情。服务端在最终保存前还会执行同一规则，避免模型绕过
 * 提示词直接返回同款表情。</p>
 */
public final class AiReplyEmojiPolicy {

    private AiReplyEmojiPolicy() {
    }

    public static Set<String> excludeReaderEmojis(
            Set<String> availableEmojis,
            Set<String> readerEmojis) {
        Set<String> candidates = new LinkedHashSet<>(
                availableEmojis == null
                        ? Collections.emptySet()
                        : availableEmojis);
        if (readerEmojis != null && !readerEmojis.isEmpty()) {
            candidates.removeAll(readerEmojis);
        }
        return candidates;
    }

    public static String validateSelection(
            List<String> selectedEmojis,
            Set<String> availableEmojis,
            Set<String> readerEmojis,
            int maxSelectedEmojis) {
        if (selectedEmojis == null || selectedEmojis.isEmpty()) {
            return null;
        }
        if (selectedEmojis.size() > maxSelectedEmojis) {
            return "自定义表情超过" + maxSelectedEmojis + "个";
        }

        Set<String> available = availableEmojis == null
                ? Collections.emptySet()
                : availableEmojis;
        Set<String> usedByReader = readerEmojis == null
                ? Collections.emptySet()
                : readerEmojis;
        for (String emoji : selectedEmojis) {
            if (usedByReader.contains(emoji)) {
                return "不能复用当前评论中的表情：" + emoji;
            }
            if (!available.contains(emoji)) {
                return "使用了不存在的自定义表情：" + emoji;
            }
        }
        return null;
    }
}
