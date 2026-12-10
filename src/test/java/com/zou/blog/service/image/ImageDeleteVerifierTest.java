package com.zou.blog.service.image;

import com.zou.blog.config.QiniuCoverProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageDeleteVerifierTest {

    private final List<String[]> sent = new ArrayList<>();
    private final MutableClock clock = new MutableClock();
    private final ImageDeleteVerifier verifier = new ImageDeleteVerifier(
            (to, code, minutes) -> sent.add(new String[]{to, code, String.valueOf(minutes)}),
            new QiniuCoverProperties(), clock);
    private final MockHttpSession session = new MockHttpSession();

    @Test
    void codeGoesToTheBloggersMailboxAndIsSixDigits() {
        ImageDeleteVerifier.SendResult result = verifier.send(session);

        assertThat(result.isSent()).isTrue();
        assertThat(result.getEmail()).isEqualTo("o****@example.invalid");
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0)[0]).isEqualTo("owner@example.invalid");
        assertThat(sent.get(0)[1]).matches("\\d{6}");
        assertThat(sent.get(0)[2]).isEqualTo("5");
    }

    @Test
    void verifiedOnceMeansNoMoreCodesForThisLogin() {
        verifier.send(session);
        assertThat(verifier.isVerified(session)).isFalse();

        verifier.verify(session, lastCode());

        assertThat(verifier.isVerified(session)).isTrue();
        // 同一次登录里再删：不用验证码，时间过了 5 分钟也一样
        clock.advance(Duration.ofHours(2));
        verifier.verify(session, null);
    }

    @Test
    void loggingInAgainRequiresANewVerification() {
        verifier.send(session);
        verifier.verify(session, lastCode());

        ImageDeleteVerifier.resetOnLogin(session);

        assertThat(verifier.isVerified(session)).isFalse();
        assertThatThrownBy(() -> verifier.verify(session, null))
                .isInstanceOf(ImageUploadException.class).hasMessageContaining("重新获取");
    }

    @Test
    void codeExpiresAfterFiveMinutes() {
        verifier.send(session);
        String code = lastCode();
        clock.advance(Duration.ofMinutes(5));

        assertThatThrownBy(() -> verifier.verify(session, code)).hasMessageContaining("过期");
        assertThat(verifier.isVerified(session)).isFalse();
    }

    @Test
    void codeWorksOnlyOnce() {
        verifier.send(session);
        String code = lastCode();
        verifier.verify(session, code);
        ImageDeleteVerifier.resetOnLogin(session);

        assertThatThrownBy(() -> verifier.verify(session, code)).isInstanceOf(ImageUploadException.class);
    }

    @Test
    void fiveWrongGuessesBurnTheCode() {
        verifier.send(session);
        String code = lastCode();
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 1; i < ImageDeleteVerifier.MAX_ATTEMPTS; i++) {
            assertThatThrownBy(() -> verifier.verify(session, wrong)).hasMessageContaining("还可以再试");
        }
        assertThatThrownBy(() -> verifier.verify(session, wrong)).hasMessageContaining("已作废");
        assertThatThrownBy(() -> verifier.verify(session, code)).hasMessageContaining("重新获取");
    }

    @Test
    void noSecondMailWithinSixtySecondsAndTheFirstCodeStillWorks() {
        verifier.send(session);
        String first = lastCode();
        clock.advance(Duration.ofSeconds(20));

        ImageDeleteVerifier.SendResult again = verifier.send(session);

        assertThat(again.isSent()).isFalse();
        assertThat(again.getResendAfterSeconds()).isEqualTo(40);
        assertThat(sent).hasSize(1);
        verifier.verify(session, first);
        assertThat(verifier.isVerified(session)).isTrue();

        ImageDeleteVerifier.resetOnLogin(session);
        clock.advance(Duration.ofSeconds(60));
        assertThat(verifier.send(session).isSent()).isTrue();
        assertThat(sent).hasSize(2);
    }

    @Test
    void mailFailureIsReportedAndNothingIsStored() {
        ImageDeleteVerifier failing = new ImageDeleteVerifier((to, code, minutes) -> {
            throw new ImageUploadException("验证码邮件发送失败：MailSendException");
        }, new QiniuCoverProperties(), clock);

        assertThatThrownBy(() -> failing.send(session)).hasMessageContaining("发送失败");
        assertThat(session.getAttribute(ImageDeleteVerifier.SESSION_KEY)).isNull();
    }

    private String lastCode() {
        return sent.get(sent.size() - 1)[1];
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-09-23T03:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
