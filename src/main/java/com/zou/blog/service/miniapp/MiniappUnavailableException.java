package com.zou.blog.service.miniapp;

/**
 * 小程序后端连不上、没配令牌或令牌被拒：页面应显示黄色提示，而不是 500。
 */
public class MiniappUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public MiniappUnavailableException(String message) {
        super(message);
    }

    public MiniappUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
