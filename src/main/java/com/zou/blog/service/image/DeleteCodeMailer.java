package com.zou.blog.service.image;

/** 发删除验证码邮件。单独抽出来是为了测试时不真发邮件。 */
public interface DeleteCodeMailer {

    void send(String to, String code, int validMinutes);
}
