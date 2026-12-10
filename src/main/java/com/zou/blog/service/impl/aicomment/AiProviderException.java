package com.zou.blog.service.impl.aicomment;

/**
 * 调用评论 AI 时的失败：errorCode 进诊断信息（如 COMMENT_AI_TIMEOUT），detail 已脱敏可公开，model 是当时请求的模型。
 */
public final class AiProviderException extends RuntimeException {
    private final String errorCode;
    private final String detail;
    private final String model;

    public AiProviderException(String errorCode, String detail) {
        this(errorCode, detail, null);
    }

    public AiProviderException(String errorCode, String detail, String model) {
        super(detail);
        this.errorCode = errorCode;
        this.detail = detail;
        this.model = model;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getDetail() {
        return detail;
    }

    public String getModel() {
        return model;
    }

    /** 还没记模型时补上本次请求的模型；已经有了就原样返回。 */
    public AiProviderException withModel(String selectedModel) {
        if (model != null && !model.trim().isEmpty()) {
            return this;
        }
        return new AiProviderException(errorCode, detail, selectedModel);
    }
}
