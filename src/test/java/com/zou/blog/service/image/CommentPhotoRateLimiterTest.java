package com.zou.blog.service.image;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommentPhotoRateLimiterTest {

    private final MutableClock clock = new MutableClock();
    private final CommentPhotoRateLimiter limiter = new CommentPhotoRateLimiter(clock);

    @Test
    void oneVisitorGetsTwelvePerTenMinutes() {
        for (int i = 0; i < CommentPhotoRateLimiter.PER_CLIENT; i++) {
            limiter.acquire("1.1.1.1");
        }
        assertThatThrownBy(() -> limiter.acquire("1.1.1.1"))
                .isInstanceOf(CommentPhotoRateLimiter.RateLimitedException.class);
        // 别的访客不受影响
        limiter.acquire("2.2.2.2");
        // 窗口过去就恢复
        clock.advance(CommentPhotoRateLimiter.CLIENT_WINDOW);
        limiter.acquire("1.1.1.1");
    }

    @Test
    void wholeSiteIsCappedPerHour() {
        for (int i = 0; i < CommentPhotoRateLimiter.GLOBAL; i++) {
            limiter.acquire("client-" + i);
        }
        assertThatThrownBy(() -> limiter.acquire("fresh"))
                .isInstanceOf(CommentPhotoRateLimiter.RateLimitedException.class)
                .hasMessageContaining("人有点多");
        clock.advance(CommentPhotoRateLimiter.GLOBAL_WINDOW);
        limiter.acquire("fresh");
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-09-23T08:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
