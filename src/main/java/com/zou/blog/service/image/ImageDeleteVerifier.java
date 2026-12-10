package com.zou.blog.service.image;

import com.zou.blog.config.QiniuCoverProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpSession;
import java.io.Serializable;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;

/**
 * 删除七牛图片前的邮箱验证码。
 *
 * <p>验证码 5 分钟内有效、只能用一次，输错 5 次作废，60 秒内不重复发信。
 * 验证通过后<b>本次登录</b>内再删都不用验证；退出登录（会话销毁）或重新登录
 * （{@link #resetOnLogin} 清掉标记）后要重新验证。都只存在会话里，不落库。</p>
 */
@Component
public class ImageDeleteVerifier {

    static final Duration VALIDITY = Duration.ofMinutes(5);
    static final Duration RESEND_INTERVAL = Duration.ofSeconds(60);
    static final int MAX_ATTEMPTS = 5;
    static final String SESSION_KEY = "imageDeleteCode";
    static final String VERIFIED_KEY = "imageDeleteVerified";

    private final DeleteCodeMailer mailer;
    private final QiniuCoverProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public ImageDeleteVerifier(DeleteCodeMailer mailer, QiniuCoverProperties properties) {
        this(mailer, properties, Clock.systemUTC());
    }

    ImageDeleteVerifier(DeleteCodeMailer mailer, QiniuCoverProperties properties, Clock clock) {
        this.mailer = mailer;
        this.properties = properties;
        this.clock = clock;
    }

    /** @return 给页面看的结果：发到哪个邮箱（打码）、多久后可重发、验证码还剩多久 */
    public synchronized SendResult send(HttpSession session) {
        long now = clock.millis();
        String email = properties.getImage().getDeleteCodeEmail();
        PendingCode current = current(session, now);
        if (current != null && now - current.sentAt < RESEND_INTERVAL.toMillis()) {
            long wait = (RESEND_INTERVAL.toMillis() - (now - current.sentAt) + 999) / 1000;
            return new SendResult(false, mask(email), wait, (current.expiresAt - now) / 1000);
        }
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        mailer.send(email, code, (int) VALIDITY.toMinutes());
        session.setAttribute(SESSION_KEY, new PendingCode(code, now, now + VALIDITY.toMillis()));
        return new SendResult(true, mask(email), RESEND_INTERVAL.getSeconds(), VALIDITY.getSeconds());
    }

    /** 本次登录是否已经验证过 */
    public boolean isVerified(HttpSession session) {
        return Boolean.TRUE.equals(session.getAttribute(VERIFIED_KEY));
    }

    /**
     * 登录成功时调用。登录只做了 changeSessionId，会话属性会原样带过来；
     * 不清掉的话，不退出直接重新登录会继承上一次的验证。
     */
    public static void resetOnLogin(HttpSession session) {
        session.removeAttribute(VERIFIED_KEY);
        session.removeAttribute(SESSION_KEY);
    }

    /** 本次登录已验证过就直接放行；否则核对验证码，不通过时抛出，消息直接给管理员看。 */
    public synchronized void verify(HttpSession session, String input) {
        if (isVerified(session)) {
            return;
        }
        long now = clock.millis();
        PendingCode current = current(session, now);
        if (current == null) {
            throw new ImageUploadException("验证码已过期或还没发送，请重新获取");
        }
        String code = input == null ? "" : input.trim();
        if (!MessageDigest.isEqual(code.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                current.code.getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
            current.attempts++;
            if (current.attempts >= MAX_ATTEMPTS) {
                session.removeAttribute(SESSION_KEY);
                throw new ImageUploadException("验证码输错 " + MAX_ATTEMPTS + " 次，已作废，请重新获取");
            }
            session.setAttribute(SESSION_KEY, current);
            throw new ImageUploadException("验证码不正确，还可以再试 " + (MAX_ATTEMPTS - current.attempts) + " 次");
        }
        session.removeAttribute(SESSION_KEY);
        session.setAttribute(VERIFIED_KEY, Boolean.TRUE);
    }

    private static PendingCode current(HttpSession session, long now) {
        Object value = session.getAttribute(SESSION_KEY);
        if (!(value instanceof PendingCode)) {
            return null;
        }
        PendingCode code = (PendingCode) value;
        if (now >= code.expiresAt) {
            session.removeAttribute(SESSION_KEY);
            return null;
        }
        return code;
    }

    /** alice@example.com → a****@example.com */
    static String mask(String email) {
        int at = email.indexOf('@');
        if (at <= 0) {
            return email;
        }
        String name = email.substring(0, at);
        if (name.length() <= 4) {
            return name.charAt(0) + "***" + email.substring(at);
        }
        return name.substring(0, 3) + "****" + name.substring(name.length() - 3) + email.substring(at);
    }

    static final class PendingCode implements Serializable {
        private static final long serialVersionUID = 1L;
        final String code;
        final long sentAt;
        final long expiresAt;
        int attempts;

        PendingCode(String code, long sentAt, long expiresAt) {
            this.code = code;
            this.sentAt = sentAt;
            this.expiresAt = expiresAt;
        }
    }

    public static final class SendResult {
        private final boolean sent;
        private final String email;
        private final long resendAfterSeconds;
        private final long validSeconds;

        SendResult(boolean sent, String email, long resendAfterSeconds, long validSeconds) {
            this.sent = sent;
            this.email = email;
            this.resendAfterSeconds = resendAfterSeconds;
            this.validSeconds = validSeconds;
        }

        /** false 表示 60 秒内发过，没有重发，之前那个验证码仍有效 */
        public boolean isSent() {
            return sent;
        }

        public String getEmail() {
            return email;
        }

        public long getResendAfterSeconds() {
            return resendAfterSeconds;
        }

        public long getValidSeconds() {
            return validSeconds;
        }
    }
}
