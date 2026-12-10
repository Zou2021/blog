package com.zou.blog.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class DailyQuoteServiceTest {
    private final RestTemplate restTemplate = new RestTemplate();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-09-05T15:50:00Z"));
    private final DailyQuoteService service = new DailyQuoteService(restTemplate, clock);

    @Test
    void concurrentTextAndVoiceShareOneRequestAndKeepEndpointValueTypes() throws Exception {
        server.expect(requestTo(DailyQuoteService.API_URL)).andRespond(withSuccess(payload("today"), MediaType.APPLICATION_JSON));
        ExecutorService executor = Executors.newFixedThreadPool(6);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Object>> futures = new ArrayList<>();
            for (int index = 0; index < 6; index++) {
                final boolean voice = index % 2 == 0;
                futures.add(executor.submit(() -> {
                    start.await();
                    return voice ? service.getVoice() : service.getQuote();
                }));
            }
            start.countDown();
            for (Future<Object> future : futures) assertNotNull(future.get(5, TimeUnit.SECONDS));
            assertEquals("true", service.getQuote().get("success"));
            assertEquals(Boolean.TRUE, service.getVoice().get("success"));
            assertEquals("https://example.com/today.mp3", service.getVoice().get("voiceUrl"));
            Map<String, String> copy = service.getQuote();
            copy.put("en", "modified by caller");
            assertEquals("today", service.getQuote().get("en"));
            server.verify();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void failureIsSharedBrieflyThenRetriesWithoutPoisoningWholeDay() {
        server.expect(requestTo(DailyQuoteService.API_URL)).andRespond(withServerError());
        server.expect(requestTo(DailyQuoteService.API_URL)).andRespond(withSuccess(payload("recovered"), MediaType.APPLICATION_JSON));
        assertEquals("false", service.getQuote().get("success"));
        assertEquals(Boolean.FALSE, service.getVoice().get("success"));
        assertEquals("", service.getVoice().get("voiceUrl"));
        assertEquals("获取音频URL失败", service.getVoice().get("message"));
        clock.advance(30_001);
        assertEquals(Boolean.TRUE, service.getVoice().get("success"));
        assertEquals("recovered", service.getQuote().get("en"));
        server.verify();
    }

    @Test
    void keepsDailyTextAfterVoiceRefreshAndChangesDateInExistingLocalTimeZone() {
        server.expect(requestTo(DailyQuoteService.API_URL)).andRespond(withSuccess(payload("today"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(DailyQuoteService.API_URL)).andRespond(withSuccess(payload("voice-refresh"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(DailyQuoteService.API_URL)).andRespond(withSuccess(payload("tomorrow"), MediaType.APPLICATION_JSON));
        assertEquals("today", service.getQuote().get("en"));
        clock.advance(300_001);
        assertEquals("https://example.com/voice-refresh.mp3", service.getVoice().get("voiceUrl"));
        assertEquals("today", service.getQuote().get("en"));
        clock.advance(300_001); // Midnight in Asia/Shanghai, still the previous date in UTC.
        assertEquals("tomorrow", service.getQuote().get("en"));
        server.verify();
    }

    @Test
    void voiceMayComeFromLaterCardAndMalformedTextUsesOriginalFallback() {
        server.expect(requestTo(DailyQuoteService.API_URL)).andRespond(withSuccess(
                "[{\"title\":\"text\"},{\"voice\":\" https://example.com/voice.mp3 \"}]", MediaType.APPLICATION_JSON));
        assertEquals("false", service.getQuote().get("success"));
        assertEquals("https://example.com/voice.mp3", service.getVoice().get("voiceUrl"));
        server.verify();
    }

    private String payload(String title) {
        return "[{\"title\":\" " + title + " \",\"summary\":\" 中文 \",\"voice\":\"https://example.com/" + title + ".mp3\"}]";
    }

    static class MutableClock extends Clock {
        private Instant instant;
        MutableClock(Instant instant) { this.instant = instant; }
        void advance(long millis) { instant = instant.plusMillis(millis); }
        public ZoneId getZone() { return ZoneId.of("Asia/Shanghai"); }
        public Clock withZone(ZoneId zone) { return Clock.fixed(instant, zone); }
        public Instant instant() { return instant; }
    }
}
