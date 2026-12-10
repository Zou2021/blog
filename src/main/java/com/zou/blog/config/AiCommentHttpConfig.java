package com.zou.blog.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * 独立的评论 AI HTTP 客户端，避免评论模型超时设置影响天气、IP 等接口。
 */
@Configuration
public class AiCommentHttpConfig {

    @Bean("aiCommentRestTemplate")
    public RestTemplate aiCommentRestTemplate(
            AiCommentProperties properties) {
        return buildRestTemplate(
                properties.getTimeout(), Math.max(properties.getTimeout(), properties.getBackgroundTextTimeoutMs()));
    }

    @Bean("aiCommentImageRestTemplate")
    public RestTemplate aiCommentImageRestTemplate(
            AiCommentProperties properties) {
        return buildRestTemplate(
                properties.getTimeout(), Math.max(properties.getImageTimeout(), properties.getBackgroundTextTimeoutMs()));
    }

    private RestTemplate buildRestTemplate(
            int configuredConnectTimeout,
            int configuredReadTimeout) {
        SimpleClientHttpRequestFactory requestFactory =
                new SimpleClientHttpRequestFactory() {
                    @Override protected void prepareConnection(java.net.HttpURLConnection connection, String method) throws java.io.IOException {
                        super.prepareConnection(connection, method);
                        if (com.total.ai.AiGenerationScope.isActive()) connection.setReadTimeout(0);
                    }
                };
        requestFactory.setConnectTimeout(
                Math.max(1000, configuredConnectTimeout));
        requestFactory.setReadTimeout(
                Math.max(1000, configuredReadTimeout));
        return new RestTemplate(requestFactory);
    }
}
