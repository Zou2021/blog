package com.zou.blog.service.impl.aicomment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.service.CommentImageDataUrlResolver;
import com.zou.blog.util.TextUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpStatusCodeException;

import java.util.Locale;

import static com.zou.blog.service.impl.aicomment.AiCommentContent.nullToEmpty;

/**
 * 评论 AI 失败的归类与对外说明：上游错误码、超时、额度耗尽，拼成「操作失败 [错误码]：详情；模型=…」，
 * 并把 API Key、Bearer 之类脱敏、截断到 140 字（这段文字会出现在后台和前台轮询结果里）。
 * 2026-10-09 从 AiCommentServiceImpl 拆出（逻辑未改）。
 */
public final class AiCommentDiagnostics {

    private static final int MAX_PUBLIC_ERROR_DETAIL_CHARS = 140;

    private final AiCommentProperties properties;
    private final ObjectMapper objectMapper;

    public AiCommentDiagnostics(AiCommentProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public AiProviderException classify(Throwable error) {
        return classify(error, properties.getTimeout());
    }

    public AiProviderException classify(Throwable error, int configuredTimeout) {
        if (error instanceof AiProviderException) {
            return (AiProviderException) error;
        }
        if (error instanceof CommentImageDataUrlResolver.ImageInputException) {
            CommentImageDataUrlResolver.ImageInputException imageError =
                    (CommentImageDataUrlResolver.ImageInputException) error;
            return new AiProviderException(
                    imageError.getErrorCode(),
                    imageError.getMessage());
        }
        if (error instanceof HttpStatusCodeException) {
            HttpStatusCodeException statusError =
                    (HttpStatusCodeException) error;
            return new AiProviderException(
                    "COMMENT_AI_HTTP_" + statusError.getRawStatusCode(),
                    "上游返回 " + statusError.getRawStatusCode()
                            + " " + statusError.getStatusText()
                            + "：" + extractUpstreamError(statusError));
        }
        if (isTimeoutError(error)) {
            return new AiProviderException(
                    "COMMENT_AI_TIMEOUT",
                    "请求超过 " + Math.max(1000, configuredTimeout) + "ms");
        }
        if (error instanceof org.springframework.web.client.ResourceAccessException) {
            return new AiProviderException(
                    "COMMENT_AI_NETWORK_ERROR",
                    safeExceptionMessage(error));
        }
        if (error instanceof com.fasterxml.jackson.core.JsonProcessingException) {
            return new AiProviderException(
                    "COMMENT_AI_RESPONSE_JSON_INVALID",
                    "上游响应不是有效 JSON：" + safeExceptionMessage(error));
        }
        if (error instanceof IllegalArgumentException
                && !TextUtils.isBlank(error.getMessage())) {
            return new AiProviderException(
                    "COMMENT_AI_OUTPUT_INVALID",
                    error.getMessage());
        }
        return new AiProviderException(
                "COMMENT_AI_REQUEST_FAILED",
                safeExceptionMessage(error));
    }

    public String failureMessage(String operation, Throwable error) {
        AiProviderException providerError = classify(error);
        String model = providerError.getModel();
        if (TextUtils.isBlank(model)) {
            model = properties.getModel();
        }
        return sanitize(operation)
                + "失败 [" + providerError.getErrorCode() + "]："
                + sanitize(providerError.getDetail())
                + "；模型="
                + sanitize(model);
    }

    public String safeExceptionMessage(Throwable error) {
        if (error == null) {
            return "未知错误";
        }
        Throwable current = error;
        String message = null;
        int depth = 0;
        while (current != null && depth++ < 10) {
            if (!TextUtils.isBlank(current.getMessage())) {
                message = current.getMessage();
            }
            current = current.getCause();
        }
        return sanitize(
                TextUtils.isBlank(message)
                        ? error.getClass().getSimpleName()
                        : message);
    }

    /**
     * 额度、余额用完这类错误重试也没用，直接放弃。
     * 单纯限流（429 且没提额度）是一时的，按普通失败等一会儿再试——2026-10-10 前 429 一律当成额度用完，一次都不重试。
     */
    public boolean isQuotaExceeded(Throwable error) {
        Throwable current = error;
        int depth = 0;
        while (current != null && depth++ < 10) {
            if (current instanceof HttpStatusCodeException) {
                HttpStatusCodeException statusException =
                        (HttpStatusCodeException) current;
                if (statusException.getStatusCode()
                        == HttpStatus.PAYMENT_REQUIRED) {
                    return true;
                }
                if (containsQuotaSignal(
                        statusException.getResponseBodyAsString())) {
                    return true;
                }
            }
            if (containsQuotaSignal(current.getMessage())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private String sanitize(String detail) {
        String sanitized = nullToEmpty(detail)
                .replaceAll("(?i)Bearer\\s+[^\\s,;]+", "Bearer ***")
                .replaceAll(
                        "(?i)(api[-_ ]?key\\s*[=:]\\s*)[^\\s,;]+",
                        "$1***")
                .replaceAll("[\\r\\n\\t]+", " ")
                .replace('|', ' ')
                .replaceAll("\\s{2,}", " ")
                .trim();
        if (properties != null) {
            String[] configuredKeys = {properties.getApiKey()};
            for (String configuredKey : configuredKeys) {
                if (!TextUtils.isBlank(configuredKey)) {
                    sanitized = sanitized.replace(configuredKey, "***");
                }
            }
        }
        if (sanitized.length() > MAX_PUBLIC_ERROR_DETAIL_CHARS) {
            return sanitized.substring(
                    0,
                    MAX_PUBLIC_ERROR_DETAIL_CHARS - 1) + "…";
        }
        return TextUtils.isBlank(sanitized) ? "未知错误" : sanitized;
    }

    private String extractUpstreamError(HttpStatusCodeException statusError) {
        String responseBody = statusError.getResponseBodyAsString();
        if (TextUtils.isBlank(responseBody)) {
            return "响应体为空";
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            String message = firstNonBlank(
                    root.path("error").path("message").asText(),
                    root.path("message").asText(),
                    root.path("msg").asText(),
                    root.path("detail").asText());
            if (!TextUtils.isBlank(message)) {
                return sanitize(message);
            }
        } catch (Exception ignored) {
            // 非 JSON 错误体仍会经过统一脱敏和截断。
        }
        return sanitize(responseBody);
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (!TextUtils.isBlank(value)) {
                return value;
            }
        }
        return null;
    }

    private static boolean isTimeoutError(Throwable error) {
        Throwable current = error;
        int depth = 0;
        while (current != null && depth++ < 10) {
            if (current instanceof java.net.SocketTimeoutException) {
                return true;
            }
            String message = current.getMessage();
            if (!TextUtils.isBlank(message)) {
                String normalized = message.toLowerCase(Locale.ROOT);
                if (normalized.contains("timed out")
                        || normalized.contains("timeout")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private static boolean containsQuotaSignal(String message) {
        String normalized = message == null
                ? ""
                : message.toLowerCase(Locale.ROOT);
        // 不再认 429 / too many requests / rate limit（限流，可重试），也不认单独的 exceeded
        // （「上下文超长」「超时」也带这个词）；额度用完的提示里总会带下面这些词之一
        return normalized.contains("quota")
                || normalized.contains("balance")
                || normalized.contains("billing")
                || normalized.contains("credit")
                || normalized.contains("额度")
                || normalized.contains("余额")
                || normalized.contains("配额");
    }
}
