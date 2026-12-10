package com.zou.blog.service.image;

/** 上传被拒绝或失败；消息直接展示给后台管理员，不含密钥。 */
public class ImageUploadException extends RuntimeException {

    public ImageUploadException(String message) {
        super(message);
    }

    public ImageUploadException(String message, Throwable cause) {
        super(message, cause);
    }
}
