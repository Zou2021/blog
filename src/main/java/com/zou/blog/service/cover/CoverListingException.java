package com.zou.blog.service.cover;

/** 七牛目录读不出来时抛出；消息直接展示给后台管理员，不含密钥。 */
public class CoverListingException extends RuntimeException {

    public CoverListingException(String message) {
        super(message);
    }

    public CoverListingException(String message, Throwable cause) {
        super(message, cause);
    }
}
