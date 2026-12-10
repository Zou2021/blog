package com.zou.blog.service.impl.aicomment;

import com.zou.blog.config.AiCommentProperties;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 审核前的本地敏感词预筛：配置里的词转小写后按字面匹配评论内容和昵称。
 * 服务里持有一个实例（编译结果要跨调用保留）。
 * 2026-10-10 从 AiCommentServiceImpl 拆出；同日改为编译完整后才发布、配置里的词变了就重编——
 * 以前先发布一个空列表再往里加，两条评论同时首次审核时可能有一条按「没有敏感词」放过；之后改配置也一直用旧的一份。
 */
public final class CommentSensitiveWords {

    /** 编译好的正则连同编译时的那份词表一起发布，读的一方不加锁也只会看到完整的一份。 */
    private volatile Compiled compiled;

    /**
     * 检查敏感词
     */
    boolean contains(String content, AiCommentProperties aiCommentProperties) {
        List<Pattern> sensitivePatterns = patternsFor(aiCommentProperties.getSensitiveWords());
        if (sensitivePatterns.isEmpty()) {
            return false;
        }

        String lowerContent = content.toLowerCase();
        for (Pattern pattern : sensitivePatterns) {
            if (pattern.matcher(lowerContent).find()) {
                return true;
            }
        }
        return false;
    }

    private List<Pattern> patternsFor(List<String> words) {
        Compiled current = compiled;
        if (current != null && current.compiledFrom(words)) {
            return current.patterns;
        }
        synchronized (this) {
            current = compiled;
            if (current == null || !current.compiledFrom(words)) {
                current = Compiled.of(words);
                compiled = current;
            }
            return current.patterns;
        }
    }

    private static final class Compiled {
        private final List<String> words;
        private final List<Pattern> patterns;

        private Compiled(List<String> words, List<Pattern> patterns) {
            this.words = words;
            this.patterns = patterns;
        }

        static Compiled of(List<String> words) {
            List<Pattern> patterns = new ArrayList<>();
            if (words != null) {
                for (String word : words) {
                    if (word != null && !word.trim().isEmpty()) {
                        patterns.add(Pattern.compile(Pattern.quote(word.toLowerCase())));
                    }
                }
            }
            return new Compiled(
                    words == null ? null : new ArrayList<>(words),
                    Collections.unmodifiableList(patterns));
        }

        boolean compiledFrom(List<String> current) {
            return Objects.equals(words, current);
        }
    }
}
