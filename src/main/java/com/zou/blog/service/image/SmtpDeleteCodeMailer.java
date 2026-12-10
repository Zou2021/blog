package com.zou.blog.service.image;

import com.zou.blog.email.BlogEmailTemplateRenderer;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;

/** 走博客现有的 QQ 邮箱发信通道（与评论通知同一个发件人），同步发送：发不出去要当场告诉管理员。 */
@Component
public class SmtpDeleteCodeMailer implements DeleteCodeMailer {

    private final JavaMailSenderImpl mailSender;

    public SmtpDeleteCodeMailer(JavaMailSenderImpl mailSender) {
        this.mailSender = mailSender;
    }

    @Override
    public void send(String to, String code, int validMinutes) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setTo(to);
            helper.setFrom(new InternetAddress(mailSender.getUsername(), "Mayday博客"));
            helper.setSubject("【博客后台】删除图片验证码");
            String plainText = "你正在博客后台「附件管理」删除七牛图片。\n\n验证码：" + code
                    + "\n\n" + validMinutes + " 分钟内有效。验证通过后，本次登录内删除不再需要验证码。\n如果不是你本人操作，请立即修改后台密码。";
            helper.setText(plainText, BlogEmailTemplateRenderer.renderImageDeleteCode(code, validMinutes));
            mailSender.send(message);
        } catch (Exception e) {
            throw new ImageUploadException("验证码邮件发送失败：" + e.getClass().getSimpleName(), e);
        }
    }
}
