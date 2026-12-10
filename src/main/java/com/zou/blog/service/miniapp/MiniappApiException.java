package com.zou.blog.service.miniapp;

/**
 * 小程序后端正常响应但业务失败（{@code success=false}），携带错误码与给人看的说明。
 */
public class MiniappApiException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String code;

    public MiniappApiException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
