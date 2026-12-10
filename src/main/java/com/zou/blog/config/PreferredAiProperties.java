package com.zou.blog.config;

import lombok.Data;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Shared preferred gateway settings; the existing provider settings remain the fallback. */
@Data
@Component
@ConfigurationProperties(prefix = "ai.preferred")
public class PreferredAiProperties {
    private boolean enabled = true;
    private String baseUrl = "";
    @ToString.Exclude
    private String apiKey = "";
    private String textModel = "gpt-6.2-astra";
    private String imageModel = "gpt-image-2-codex";
    private int connectTimeoutMs = 2000;
    private int textTimeoutMs = 45000;
    private int imageTimeoutMs = 90000;
    private int referenceImageTimeoutMs = 180000;
    private long cooldownMs = 30000;

    public boolean isConfigured() {
        return enabled && apiKey != null && !apiKey.trim().isEmpty()
                && baseUrl != null && !baseUrl.trim().isEmpty();
    }

    public String endpoint(String path) {
        String base = baseUrl == null ? "" : baseUrl.trim().replaceAll("/+$", "");
        return base + path;
    }
}
