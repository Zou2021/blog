package com.zou.blog.config;

import lombok.Data;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Configuration for AI comment auditing and automatic replies.
 *
 * <p>Existing fallback for comment auditing and replies, including image understanding.
 * The preferred gateway is configured independently in {@link PreferredAiProperties}.</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai.comment")
public class AiCommentProperties {

    private boolean auditEnabled = true;

    private boolean replyEnabled = true;

    @ToString.Exclude
    private String apiKey = "";

    private String baseUrl = "https://zhi-api.com/v1";

    private String model = "gpt-6-luna";

    private int maxTokens = 500;

    private double temperature = 0.7;

    private int timeout = 30000;

    /**
     * 图片理解通常比纯文本请求更慢，使用独立超时避免偶发慢响应被过早中断。
     */
    private int imageTimeout = 90000;

    /** Background comment jobs outlive the browser's short polling window. */
    private int backgroundTextTimeoutMs = 300000;
    private int backgroundImageTimeoutMs = 600000;

    private double auditConfidenceThreshold = 0.7;

    private double replyQualityThreshold = 0.6;

    private int maxRetries = 3;

    private long retryInterval = 1000;

    private List<String> sensitiveWords;

    private boolean enableLocalFilter = true;

    private String bloggerName = "博主";

    private String bloggerAvatar = "";

    private String replyStyle = "friendly";

    public String getChatCompletionsUrl() {
        return toChatCompletionsUrl(baseUrl);
    }

    private String toChatCompletionsUrl(String baseUrl) {
        String normalizedBaseUrl = baseUrl == null ? "" : baseUrl.trim();
        while (normalizedBaseUrl.endsWith("/")) {
            normalizedBaseUrl = normalizedBaseUrl.substring(
                    0, normalizedBaseUrl.length() - 1);
        }
        if (normalizedBaseUrl.isEmpty()) {
            return "";
        }
        if (normalizedBaseUrl.endsWith("/chat/completions")) {
            return normalizedBaseUrl;
        }
        return normalizedBaseUrl + "/chat/completions";
    }
}
