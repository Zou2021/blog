package com.total.ai;

/** Terminal outcomes must never restart on a less restrictive provider. No upstream body/cause is retained. */
public final class OfficialAiStop extends RuntimeException {
    public enum Kind { REFUSAL, PARTIAL_STREAM, CANCELLED, INVALID_INPUT, UNAVAILABLE }
    private final Kind kind;
    public enum Failure {
        OFFICIAL_UNAVAILABLE("官方 AI 服务暂时不可用，请稍后再试。"),
        OFFICIAL_QUOTA("官方 AI 服务额度不足，请稍后再试。"),
        OFFICIAL_OUTPUT_LIMIT("官方生成达到输出上限，本次结果不完整。"),
        OFFICIAL_BAD_RESULT("官方 AI 返回的结果未通过校验，请稍后再试。"),
        OFFICIAL_TIMEOUT("等待官方 AI 响应超时，请稍后再试。");
        private final String message;
        Failure(String message) { this.message = message; }
        public String message() { return message; }
    }
    private final Failure failure;
    public OfficialAiStop(Kind kind){super(message(kind));this.kind=kind;this.failure=null;}
    public OfficialAiStop(Failure failure){super(failure.message());this.kind=Kind.UNAVAILABLE;this.failure=failure;}
    public Failure getFailure() { return failure; }
    public Kind getKind(){return kind;}
    private static String message(Kind k){
        switch(k){case REFUSAL:return "请求未通过 AI 内容安全校验。";case CANCELLED:return "生成已取消。";
            case UNAVAILABLE:return "官方 AI 服务未完成本次请求，请稍后重试。";
            case INVALID_INPUT:return "AI 请求内容不合法或超出限制。";default:return "AI 流式响应中断，请确认已收到的内容后重试。";}
    }
}
