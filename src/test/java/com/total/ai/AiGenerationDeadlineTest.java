package com.total.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.Base64;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class AiGenerationDeadlineTest {
    @Test void defaultDeadlineIsFiniteAndReadsNeverBecomeUnlimited() {
        assertEquals(1234, AiGenerationScope.readTimeout(1234));
        long started = System.currentTimeMillis();
        try (AiGenerationScope ignored = AiGenerationScope.open()) {
            long remaining = AiGenerationScope.remainingMillis();
            assertTrue(remaining > TimeUnit.MINUTES.toMillis(29));
            assertTrue(remaining <= TimeUnit.MINUTES.toMillis(30));
            assertTrue(AiGenerationScope.deadlineEpochMillis() <= started + TimeUnit.MINUTES.toMillis(30) + 20);
            assertTrue(AiGenerationScope.readTimeout(1) > 1, "saved work retains the longer server budget");
        }
        assertFalse(AiGenerationScope.isActive());
        assertEquals(1234, AiGenerationScope.readTimeout(1234));
    }

    @Test void nestedScopesCannotRestartTheOriginalAcceptanceWindow() {
        long original = System.currentTimeMillis() + 10000;
        try (AiGenerationScope first = AiGenerationScope.openUntil(original)) {
            try (AiGenerationScope later = AiGenerationScope.openUntil(original + 600000)) {
                assertEquals(original, AiGenerationScope.deadlineEpochMillis());
                try (AiGenerationScope fresh = AiGenerationScope.open()) {
                    assertEquals(original, AiGenerationScope.deadlineEpochMillis());
                }
            }
            long earlier = original - 5000;
            try (AiGenerationScope child = AiGenerationScope.openUntil(earlier)) {
                assertEquals(earlier, AiGenerationScope.deadlineEpochMillis());
            }
            assertEquals(original, AiGenerationScope.deadlineEpochMillis());
        }
        assertEquals(0L, AiGenerationScope.deadlineEpochMillis());
    }

    @Test void anAlreadyExpiredSavedDeadlineCannotBeRenewedOrTurnedIntoAnInfiniteRead() {
        try (AiGenerationScope first = AiGenerationScope.openUntil(System.currentTimeMillis() - 1)) {
            assertThrows(AiGenerationScope.DeadlineExceededException.class, AiGenerationScope::remainingMillis);
            assertThrows(AiGenerationScope.DeadlineExceededException.class, () -> AiGenerationScope.readTimeout(1000));
            try (AiGenerationScope retry = AiGenerationScope.open()) {
                assertThrows(AiGenerationScope.DeadlineExceededException.class, AiGenerationScope::remainingMillis);
            }
        }
        assertFalse(AiGenerationScope.isActive());
    }

    @Test void officialWorkerReceivesTheSameSavedDeadlineRatherThanANewThirtyMinutes() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            server.enqueue(new MockResponse().setBody(completed("done")));
            OfficialAiProperties properties = settings(server);
            AtomicLong observed = new AtomicLong();
            long deadline = System.currentTimeMillis() + 5000;
            try (OfficialAiClient client = client(properties);
                 AiGenerationScope scope = AiGenerationScope.openUntil(deadline)) {
                assertNotNull(client.text(request(), 10, raw -> {
                    observed.set(AiGenerationScope.deadlineEpochMillis());
                    return raw;
                }));
                assertEquals(deadline, observed.get());
                assertEquals(1, server.getRequestCount());
            }
        }
    }

    @Test void officialSavedTextStopsAtTheOriginalDeadlineEvenBeforeHeadersArrive() {
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            try (MockWebServer server = new MockWebServer()) {
                server.start();
                server.enqueue(new MockResponse().setHeadersDelay(800, TimeUnit.MILLISECONDS).setBody(completed("late")));
                try (OfficialAiClient client = client(settings(server));
                     AiGenerationScope scope = AiGenerationScope.openUntil(System.currentTimeMillis() + 180)) {
                    assertThrows(AiGenerationScope.DeadlineExceededException.class, () -> client.text(request(), 10, raw -> raw));
                    assertEquals(1, server.getRequestCount());
                }
            }
        });
    }

    @Test void continuousOfficialResponseBytesDoNotExtendTheWholeCallDeadline() {
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            try (MockWebServer server = new MockWebServer()) {
                server.start();
                try (OfficialAiClient client = client(settings(server))) {
                    server.enqueue(new MockResponse().setBody(completed("warm")));
                    try (AiGenerationScope warm = AiGenerationScope.openUntil(System.currentTimeMillis() + 3000)) {
                        assertNotNull(client.text(request(), 10, raw -> raw));
                    }
                    assertEquals(1, server.getRequestCount());
                    AtomicInteger deltas = new AtomicInteger();
                    StringBuilder body = new StringBuilder();
                    for (int i = 0; i < 100; i++) body.append("data: {\"type\":\"response.output_text.delta\",\"delta\":\"x\"}\n\n");
                    body.append("data: {\"type\":\"response.completed\",\"response\":")
                            .append(completed(String.join("", Collections.nCopies(100, "x")))).append("}\n\n");
                    server.enqueue(new MockResponse().setHeader("Content-Type", "text/event-stream")
                            .setBody(body.toString()).throttleBody(128, 50, TimeUnit.MILLISECONDS));
                    try (AiGenerationScope scope = AiGenerationScope.openUntil(System.currentTimeMillis() + 750)) {
                        assertThrows(AiGenerationScope.DeadlineExceededException.class,
                                () -> client.stream(request(), 10, delta -> deltas.incrementAndGet(), raw -> raw));
                    }
                    assertTrue(deltas.get() > 1, "the client must have consumed continuous output before its original deadline expires");
                    assertEquals(2, server.getRequestCount(), "one warmup and exactly one streaming request; no retry");
                }
            }
        });
    }

    @Test void expiredOfficialWorkDoesNotSendAnotherNetworkRequest() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            try (OfficialAiClient client = client(settings(server));
                 AiGenerationScope scope = AiGenerationScope.openUntil(System.currentTimeMillis() - 1)) {
                assertThrows(AiGenerationScope.DeadlineExceededException.class, () -> client.text(request(), 10, raw -> raw));
                assertEquals(0, server.getRequestCount());
            }
        }
    }

    @Test void supplierSavedImageIgnoresTheOldShortBudgetButHonorsTheSharedDeadline() {
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            try (MockWebServer server = new MockWebServer()) {
                server.start();
                ImageSupplierProperties settings = new ImageSupplierProperties();
                settings.setBaseUrl(server.url("/v1").toString());
                settings.setApiKey("isolated-test");
                settings.setTimeoutMs(10);
                ObjectMapper json = new ObjectMapper();
                ImageSupplierClient client = new ImageSupplierClient(settings, json, new OkHttpClient(), true);
                try {
                    server.enqueue(new MockResponse().setHeadersDelay(120, TimeUnit.MILLISECONDS).setBody(image()));
                    try (AiGenerationScope scope = AiGenerationScope.openUntil(System.currentTimeMillis() + 1000)) {
                        assertTrue(client.generate(json.createObjectNode().put("prompt", "a potato"), Collections.emptyList(), 5).length > 0);
                    }
                    server.enqueue(new MockResponse().setHeadersDelay(800, TimeUnit.MILLISECONDS).setBody(image()));
                    try (AiGenerationScope scope = AiGenerationScope.openUntil(System.currentTimeMillis() + 180)) {
                        assertThrows(Exception.class, () -> client.generate(json.createObjectNode().put("prompt", "a potato"), Collections.emptyList(), 5));
                    }
                    assertEquals(2, server.getRequestCount());
                } finally {
                    client.close();
                }
            }
        });
    }

    private OfficialAiProperties settings(MockWebServer server) {
        OfficialAiProperties settings = new OfficialAiProperties();
        settings.setBaseUrl(server.url("/v1").toString());
        settings.setApiKey(UUID.randomUUID().toString());
        settings.setTextTimeoutMs(20);
        return settings;
    }

    private OfficialAiClient client(OfficialAiProperties settings) {
        return new OfficialAiClient(settings, new OkHttpClient(), () -> System.nanoTime() / 1000000, true);
    }

    private String request() { return "{\"messages\":[{\"role\":\"user\",\"content\":\"hello\"}]}"; }
    private String completed(String text) {
        return "{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"" + text + "\"}]}]}";
    }

    private String image() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", output);
        return "{\"data\":[{\"b64_json\":\"" + Base64.getEncoder().encodeToString(output.toByteArray()) + "\"}]}";
    }
}
