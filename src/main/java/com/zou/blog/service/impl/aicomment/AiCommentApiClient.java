package com.zou.blog.service.impl.aicomment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.service.CommentImageDataUrlResolver;
import com.zou.blog.service.PreferredAiClient;
import com.zou.blog.util.TextUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/**
 * 评论审核 / 回复先尝试共享首选网关，完整有效结果才采用；不可用时走原固定的 Zhi gpt-6-luna。
 * 原备用链的带图请求、重试与额度处理保持不变。
 * 2026-10-10 从 AiCommentServiceImpl 拆出（逻辑未改）。
 */
@Slf4j
public final class AiCommentApiClient {

    /** 带图请求的 max_tokens（审核和回复共用）。 */
    static final int MULTIMODAL_MAX_TOKENS = 4096;
    private static final String COMMENT_AI_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                    + "AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/138.0.0.0 Safari/537.36 total-blog/2.0";
    private static final String COMMENT_AI_MODEL = "gpt-6-luna";
    private static final String COMMENT_AI_API_URL =
            "https://zhi-api.com/v1/chat/completions";

    private final AiCommentProperties aiCommentProperties;
    private final RestTemplate restTemplate;
    private final RestTemplate imageRestTemplate;
    private final ObjectMapper objectMapper;
    private final CommentImageDataUrlResolver commentImageDataUrlResolver;
    private final AiCommentDiagnostics diagnostics;
    private final PreferredAiClient preferredAiClient;

    public AiCommentApiClient(
            AiCommentProperties aiCommentProperties,
            RestTemplate restTemplate,
            RestTemplate imageRestTemplate,
            ObjectMapper objectMapper,
            CommentImageDataUrlResolver commentImageDataUrlResolver,
            AiCommentDiagnostics diagnostics) {
        this(aiCommentProperties, restTemplate, imageRestTemplate, objectMapper,
                commentImageDataUrlResolver, diagnostics, null);
    }

    public AiCommentApiClient(
            AiCommentProperties aiCommentProperties,
            RestTemplate restTemplate,
            RestTemplate imageRestTemplate,
            ObjectMapper objectMapper,
            CommentImageDataUrlResolver commentImageDataUrlResolver,
            AiCommentDiagnostics diagnostics,
            PreferredAiClient preferredAiClient) {
        this.aiCommentProperties = aiCommentProperties;
        this.restTemplate = restTemplate;
        this.imageRestTemplate = imageRestTemplate;
        this.objectMapper = objectMapper;
        this.commentImageDataUrlResolver = commentImageDataUrlResolver;
        this.diagnostics = diagnostics;
        this.preferredAiClient = preferredAiClient;
    }

    /**
     * 所有文字、图片和斗图评论审核/回复优先网关，失败后保留 Zhi gpt-6-luna。
     */
    public AiApiCallResult callUnifiedAiApi(
            String systemPrompt,
            String userPrompt,
            List<CommentImageInputs.Input> imageInputs,
            List<CommentThreadContext.Entry> conversation,
            Comments currentComment,
            int maxTokens,
            double temperature) throws Exception {
        return callUnifiedAiApi(systemPrompt, userPrompt, imageInputs, conversation,
                currentComment, maxTokens, temperature, null);
    }

    public AiApiCallResult callUnifiedAiApi(
            String systemPrompt,
            String userPrompt,
            List<CommentImageInputs.Input> imageInputs,
            List<CommentThreadContext.Entry> conversation,
            Comments currentComment,
            int maxTokens,
            double temperature,
            Predicate<String> preferredAnswerValidator) throws Exception {
        List<CommentImageInputs.Input> normalizedImageInputs = imageInputs == null
                ? Collections.emptyList()
                : imageInputs;
        List<String> imageUrls = new ArrayList<>(normalizedImageInputs.size());
        for (CommentImageInputs.Input imageInput : normalizedImageInputs) {
            imageUrls.add(imageInput.getUrl());
        }
        List<String> resolvedImageInputs;
        boolean imagesUnavailable=false;
        try { resolvedImageInputs=imageUrls.isEmpty()?Collections.emptyList():commentImageDataUrlResolver.resolveAll(imageUrls); }
        catch(CommentImageDataUrlResolver.ImageInputException unavailable){
            if(currentComment==null)throw unavailable; // Moderation must not approve an image it could not inspect.
            normalizedImageInputs=Collections.emptyList();resolvedImageInputs=Collections.emptyList();imagesUnavailable=true;
            log.warn("回复上下文图片不可用，仅依据文字回应: commentId={}",currentComment.getId());
        }

        ObjectNode requestBody = objectMapper.createObjectNode();
        requestBody.put("max_tokens", maxTokens);
        requestBody.put("temperature", temperature);

        ArrayNode messages = requestBody.putArray("messages");
        if (!TextUtils.isBlank(systemPrompt)) {
            ObjectNode systemMessage = messages.addObject();
            systemMessage.put("role", "system");
            systemMessage.put("content", imagesUnavailable ? systemPrompt + "\n部分历史图片暂时无法读取。只依据文字回应，不得声称看到了这些图片或猜测图片细节。" : systemPrompt);
        }

        if (currentComment == null) {
            AiChatMessages.appendSingleUserMessage(
                    messages,
                    userPrompt,
                    normalizedImageInputs,
                    resolvedImageInputs);
        } else {
            AiChatMessages.appendReplyConversation(
                    messages,
                    userPrompt,
                    conversation,
                    currentComment,
                    normalizedImageInputs,
                    resolvedImageInputs);
        }

        if (preferredAiClient != null) {
            String preferredAnswer = preferredAiClient.complete(requestBody, answer ->
                    acceptsPreferredAnswer(answer, currentComment, userPrompt)
                            && (preferredAnswerValidator == null || preferredAnswerValidator.test(answer)));
            if (preferredAnswer != null) return new AiApiCallResult(preferredAnswer, preferredAiClient.textModel());
        }
        CommentAiRoute route = resolveCommentAiRoute(!normalizedImageInputs.isEmpty());

        int maxRetries = Math.max(1, aiCommentProperties.getMaxRetries());
        AiProviderException lastException = null;
        List<CommentAiAttempt> routeAttempts = route.attempts;
        for (int routeIndex = 0; routeIndex < routeAttempts.size(); routeIndex++) {
            CommentAiAttempt selectedRoute = routeAttempts.get(routeIndex);
            requestBody.put("model", selectedRoute.model);
            String serializedRequest = objectMapper.writeValueAsString(requestBody);
            int attempt = 0;
            while (attempt < maxRetries) {
                try {
                    HttpHeaders headers = new HttpHeaders();
                    headers.setContentType(MediaType.APPLICATION_JSON);
                    headers.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
                    headers.setBearerAuth(selectedRoute.apiKey);
                    headers.set(HttpHeaders.USER_AGENT, COMMENT_AI_USER_AGENT);
                    HttpEntity<String> requestEntity = new HttpEntity<>(
                            serializedRequest,
                            headers);
                    RestTemplate requestClient = route.multimodal
                            ? imageRestTemplate : restTemplate;
                    ResponseEntity<String> response = requestClient.exchange(
                            route.apiUrl,
                            HttpMethod.POST,
                            requestEntity,
                            String.class);
                    if (response.getStatusCode() != HttpStatus.OK
                            || response.getBody() == null) {
                        throw new RuntimeException(
                                route.providerName + " API returned "
                                        + response.getStatusCode());
                    }

                    JsonNode choices = objectMapper.readTree(
                            response.getBody()).path("choices");
                    if (!choices.isArray() || choices.size() == 0) {
                        throw new AiProviderException(
                                "COMMENT_AI_RESPONSE_MISSING_CHOICES",
                                "响应中没有 choices",
                                selectedRoute.model);
                    }

                    JsonNode firstChoice = choices.get(0);
                    JsonNode contentNode = firstChoice
                            .path("message")
                            .path("content");
                    // "content": null 用 asText() 会变成字符串 "null"，被当成模型的回答；按空内容处理，走下面的重试
                    String responseContent = contentNode.isNull() ? "" : contentNode.asText();
                    if (TextUtils.isBlank(responseContent)) {
                        String finishReason = firstChoice
                                .path("finish_reason")
                                .asText("未提供");
                        boolean hasReasoningContent = !TextUtils.isBlank(firstChoice
                                .path("message")
                                .path("reasoning_content")
                                .asText());
                        throw new AiProviderException(
                                "COMMENT_AI_EMPTY_FINAL_CONTENT",
                                "模型未返回最终内容（finish_reason="
                                        + finishReason
                                        + "，reasoning_content="
                                        + (hasReasoningContent ? "有" : "无")
                                        + "）",
                                selectedRoute.model);
                    }
                    return new AiApiCallResult(responseContent, selectedRoute.model);
                } catch (Exception e) {
                    int routeTimeout = route.multimodal
                            ? aiCommentProperties.getImageTimeout()
                            : aiCommentProperties.getTimeout();
                    lastException = diagnostics.classify(e, routeTimeout)
                            .withModel(selectedRoute.model);
                    if (diagnostics.isQuotaExceeded(e)) {
                        throw lastException;
                    }
                    attempt++;
                    log.warn(
                            "{}评论请求失败，准备重试: attempt={}/{}, model={}, code={}, error={}",
                            route.providerName,
                            attempt,
                            maxRetries,
                            selectedRoute.model,
                            lastException.getErrorCode(),
                            lastException.getDetail());
                    if (attempt < maxRetries && !pauseBeforeRetry()) {
                        throw lastException;
                    }
                }
            }
        }

        if (lastException != null) {
            throw lastException;
        }
        throw new AiProviderException(
                "COMMENT_AI_REQUEST_FAILED",
                "请求失败，未取得上游错误信息");
    }

    private boolean acceptsPreferredAnswer(String answer, Comments currentComment, String userPrompt) {
        if (currentComment == null && "Hello".equals(userPrompt)) return !TextUtils.isBlank(answer);
        try {
            int start = answer.indexOf('{');
            int end = answer.lastIndexOf('}');
            if (start < 0 || end <= start) return false;
            JsonNode json = objectMapper.readTree(answer.substring(start, end + 1));
            if (currentComment == null) {
                double confidence = json.path("confidence").asDouble(Double.NaN);
                return json.path("approved").isBoolean() && json.path("confidence").isNumber()
                        && Double.isFinite(confidence) && confidence >= 0.0
                        && confidence <= 1.0;
            }
            return json.path("reply").isTextual() && !json.path("reply").asText().trim().isEmpty()
                    && json.path("emojis").isArray();
        } catch (Exception invalidResponse) {
            return false;
        }
    }

    /**
     * 两次重试之间等 ai.comment.retry-interval 毫秒（2026-10-10 前这项配置没被读过，失败后立刻连发）。
     * 评论处理在后台线程里跑，不占用户的请求。线程被中断就不再重试。
     */
    private boolean pauseBeforeRetry() {
        long interval = aiCommentProperties.getRetryInterval();
        if (interval <= 0) {
            return true;
        }
        try {
            Thread.sleep(interval);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private CommentAiRoute resolveCommentAiRoute(boolean multimodal) {
        return validateCommentAiRoute(new CommentAiRoute(
                "Zhi",
                aiCommentProperties.getChatCompletionsUrl(),
                multimodal,
                Collections.singletonList(new CommentAiAttempt(
                        aiCommentProperties.getApiKey(),
                        aiCommentProperties.getModel()))));
    }

    private CommentAiRoute validateCommentAiRoute(CommentAiRoute route) {
        if (route.attempts == null || route.attempts.isEmpty()) {
            throw new AiProviderException(
                    "COMMENT_AI_CONFIG_MISSING",
                    route.providerName + " API Key 未配置",
                    null);
        }
        for (CommentAiAttempt attempt : route.attempts) {
            if (TextUtils.isBlank(attempt.apiKey)) {
                throw new AiProviderException(
                        "COMMENT_AI_CONFIG_MISSING",
                        route.providerName + " API Key 未配置",
                        attempt.model);
            }
            if (!COMMENT_AI_MODEL.equals(attempt.model)) {
                throw new AiProviderException(
                        "COMMENT_AI_MODEL_INVALID",
                        "评论审核/回复模型配置不受支持",
                        attempt.model);
            }
        }
        if (!COMMENT_AI_API_URL.equals(route.apiUrl)) {
            throw new AiProviderException(
                    "COMMENT_AI_ENDPOINT_INVALID",
                    route.providerName + " 评论接口地址不受信任",
                    route.attempts.get(0).model);
        }
        return route;
    }

    public static final class AiApiCallResult {
        private final String content;
        private final String model;

        private AiApiCallResult(String content, String model) {
            this.content = content;
            this.model = model;
        }

        String getContent() {
            return content;
        }

        String getModel() {
            return model;
        }
    }

    private static final class CommentAiRoute {
        private final String providerName;
        private final String apiUrl;
        private final boolean multimodal;
        private final List<CommentAiAttempt> attempts;

        private CommentAiRoute(
                String providerName,
                String apiUrl,
                boolean multimodal,
                List<CommentAiAttempt> attempts) {
            this.providerName = providerName;
            this.apiUrl = apiUrl;
            this.multimodal = multimodal;
            this.attempts = attempts;
        }
    }

    private static final class CommentAiAttempt {
        private final String apiKey;
        private final String model;

        private CommentAiAttempt(String apiKey, String model) {
            this.apiKey = apiKey;
            this.model = model;
        }
    }
}
