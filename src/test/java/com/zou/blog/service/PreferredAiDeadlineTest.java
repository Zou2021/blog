package com.zou.blog.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.zou.blog.config.PreferredAiProperties;
import com.zou.blog.service.image.ArticleImageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real loopback sockets prove a total deadline, rather than an idle read timeout. */
class PreferredAiDeadlineTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @Timeout(6)
    void textDripCannotResetTheDeadlineAndItsSocketIsAborted() throws Exception {
        try (DripServer server = new DripServer()) {
            PreferredAiClient client = client(server.port(), mock(ArticleImageService.class));
            long started = System.nanoTime();
            assertNull(client.complete(request(), text -> true));
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            assertTrue(elapsedMs < 1800, "total deadline must release fallback, elapsed=" + elapsedMs);
            assertTrue(server.writes.get() >= 2, "response must actively drip more often than the idle timeout");
            assertTrue(server.aborted.await(1500, TimeUnit.MILLISECONDS), "deadline must close the live response socket");
        }
    }

    @Test
    @Timeout(6)
    void imageDripHasAnIndependentDeadlineAndCannotLeaveAnUploadOrLiveSocket() throws Exception {
        try (DripServer server = new DripServer(true)) {
            ArticleImageService images = mock(ArticleImageService.class);
            PreferredAiClient client = client(server.port(), images);
            long started = System.nanoTime();
            assertNull(client.generateRequestedImage("请生成一张湖边小猫照片"));
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            assertTrue(elapsedMs < 1800, "image deadline must release fallback, elapsed=" + elapsedMs);
            assertTrue(server.writes.get() >= 2);
            assertTrue(server.aborted.await(1500, TimeUnit.MILLISECONDS), "image deadline must close the live response socket");
            verifyNoInteractions(images);
            assertEquals(1, server.imageCalls.get(), "the image endpoint itself must be deadline-tested");
        }
    }

    @Test
    @Timeout(6)
    void referenceImageGenerationHasItsOwnBoundedDeadline() throws Exception {
        try(DripServer server=new DripServer(true)) {
            ArticleImageService images=mock(ArticleImageService.class);
            long started=System.nanoTime();
            assertEquals(ImageGenerationResult.Status.FAILED,
                    client(server.port(),images).requestImage("换成白猫","乡村夕阳",referenceData()).getStatus());
            assertEquals(1,server.imageCalls.get());
            assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started)<1800);
            assertTrue(server.aborted.await(1500,TimeUnit.MILLISECONDS));verifyNoInteractions(images);
        }
    }

    @Test
    @Timeout(6)
    void referenceAnalysisHasATotalDeadlineAndNeverStartsGenerationAfterTimeout() throws Exception {
        try (DripServer server = new DripServer()) {
            ArticleImageService images=mock(ArticleImageService.class);
            PreferredAiClient client=client(server.port(),images);
            long started=System.nanoTime();
            assertEquals(ImageGenerationResult.Status.FAILED,
                    client.requestImage("换成白猫","乡村夕阳和猫",referenceData()).getStatus());
            assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started)<1800);
            assertTrue(server.aborted.await(1500,TimeUnit.MILLISECONDS));
            assertEquals(0,server.imageCalls.get());verifyNoInteractions(images);
        }
    }

    @Test
    @Timeout(6)
    void productionTransportAcceptsACompleteResponseBeforeTheDeadline() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] body = "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"完整回答\"}}]}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream output = exchange.getResponseBody()) { output.write(body); }
        });
        server.start();
        try {
            assertEquals("完整回答", client(server.getAddress().getPort(), mock(ArticleImageService.class)).complete(request(), text -> true));
        } finally {
            server.stop(0);
        }
    }

    private String referenceData()throws Exception {
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",out);return "data:image/png;base64,"+java.util.Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private PreferredAiClient client(int port, ArticleImageService images) {
        PreferredAiProperties properties = new PreferredAiProperties();
        properties.setBaseUrl("http://127.0.0.1:" + port + "/v1");
        properties.setApiKey("offline-test-key");
        properties.setConnectTimeoutMs(200);
        properties.setTextTimeoutMs(500);
        properties.setImageTimeoutMs(500);
        properties.setReferenceImageTimeoutMs(500);
        return new PreferredAiClient(properties, mapper, images);
    }

    private ObjectNode request() {
        ObjectNode request = mapper.createObjectNode();
        request.putArray("messages").addObject().put("role", "user").put("content", "解释文章");
        return request;
    }

    private static final class DripServer implements AutoCloseable {
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final ExecutorService executor = Executors.newSingleThreadExecutor();
        final CountDownLatch aborted = new CountDownLatch(1);
        final AtomicInteger writes = new AtomicInteger();
        final AtomicInteger imageCalls = new AtomicInteger();

        DripServer() throws IOException {
            this(false);
        }

        DripServer(boolean approveAnalysis) throws IOException {
            server.setExecutor(executor);
            server.createContext("/v1/", this::drip);
            if (approveAnalysis) server.createContext("/v1/chat/completions", exchange -> {
                ObjectMapper mapper = new ObjectMapper();
                ObjectNode response = mapper.createObjectNode();
                ObjectNode choice = response.putArray("choices").addObject();
                choice.put("finish_reason", "stop");
                choice.putObject("message").put("content", "{\"requested\":true,\"category\":\"safe\",\"confidence\":0.99,\"prompt\":\"A cat at sunset\"}");
                byte[] body = mapper.writeValueAsBytes(response);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream output = exchange.getResponseBody()) { output.write(body); }
            });
            server.start();
        }

        int port() { return server.getAddress().getPort(); }

        void drip(HttpExchange exchange) throws IOException {
            if (exchange.getRequestURI().getPath().contains("/images/")) imageCalls.incrementAndGet();
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write('{');
                output.flush();
                // 60ms is well within the client's 500ms idle timeout; only the whole-call
                // deadline can end this attempt before the 4.2 second response completes.
                for (int i = 0; i < 70; i++) {
                    output.write(' ');
                    output.flush();
                    writes.incrementAndGet();
                    Thread.sleep(60);
                }
                output.write('}');
            } catch (IOException closedConnection) {
                aborted.countDown();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        }

        @Override
        public void close() {
            server.stop(0);
            executor.shutdownNow();
        }
    }
}
