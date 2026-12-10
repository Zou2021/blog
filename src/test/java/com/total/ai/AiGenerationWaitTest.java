package com.total.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class AiGenerationWaitTest {
    @Test void nativeImageWaitsForCompletionPastTheConfiguredImageDeadline() throws Exception {
        try(MockWebServer server=new MockWebServer()) {
            server.start();OfficialAiProperties settings=new OfficialAiProperties();
            settings.setBaseUrl(server.url("/v1").toString());settings.setApiKey(UUID.randomUUID().toString());settings.setImageTimeoutMs(20);
            java.io.ByteArrayOutputStream png=new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",png);
            server.enqueue(new MockResponse().setHeadersDelay(180,TimeUnit.MILLISECONDS).setBody("{\"data\":[{\"b64_json\":\""
                    +java.util.Base64.getEncoder().encodeToString(png.toByteArray())+"\"}]}"));
            try(OfficialAiClient client=new OfficialAiClient(settings,new OkHttpClient(),()->System.nanoTime()/1000000,true);
                AiGenerationScope scope=AiGenerationScope.open()) {
                java.util.List<GeneratedImageMedia> result=client.generateMedia("{\"prompt\":\"一只猫\"}",10,false);
                assertEquals(1,result.size());assertArrayEquals(png.toByteArray(),result.get(0).bytes);
                assertEquals(1,server.getRequestCount());
            }
        }
    }

    @Test void savedGenerationWaitsPastBothConfiguredAndCallerDeadlines() throws Exception {
        try(MockWebServer server=new MockWebServer()) {
            server.start();OfficialAiProperties settings=new OfficialAiProperties();
            settings.setBaseUrl(server.url("/v1").toString());settings.setApiKey(UUID.randomUUID().toString());
            settings.setTextTimeoutMs(20);
            try(OfficialAiClient client=new OfficialAiClient(settings,new OkHttpClient(),()->System.nanoTime()/1000000,true)) {
                server.enqueue(new MockResponse().setHeadersDelay(180,TimeUnit.MILLISECONDS).setBody(completed("结果已完成")));
                long started=System.nanoTime();
                try(AiGenerationScope scope=AiGenerationScope.open()) {
                    String result=client.text(request(),10,raw->raw);
                    assertTrue(result.contains("结果已完成"));
                }
                assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started)>=150);
                assertEquals(1,server.getRequestCount());assertFalse(AiGenerationScope.isActive());
            }
        }
    }

    @Test void upstreamQuotaStillReturnsToFallbackWithoutWaitingOrRetrying() throws Exception {
        try(MockWebServer server=new MockWebServer()) {
            server.start();OfficialAiProperties settings=new OfficialAiProperties();
            settings.setBaseUrl(server.url("/v1").toString());settings.setApiKey(UUID.randomUUID().toString());
            try(OfficialAiClient client=new OfficialAiClient(settings,new OkHttpClient(),()->System.nanoTime()/1000000,true);
                AiGenerationScope scope=AiGenerationScope.open()) {
                server.enqueue(new MockResponse().setResponseCode(429).setBody("{\"error\":{\"code\":\"insufficient_quota\"}}"));
                assertNull(client.text(request(),10,raw->raw));assertEquals(1,server.getRequestCount());
            }
        }
    }

    @Test void scopesAreNestedAndDoNotLeakToOtherThreads() throws Exception {
        assertFalse(AiGenerationScope.isActive());
        try(AiGenerationScope first=AiGenerationScope.open()) {
            try(AiGenerationScope second=AiGenerationScope.open()) {assertTrue(AiGenerationScope.isActive());}
            assertTrue(AiGenerationScope.isActive());
            java.util.concurrent.FutureTask<Boolean> other=new java.util.concurrent.FutureTask<>(AiGenerationScope::isActive);
            new Thread(other).start();assertFalse(other.get());
        }
        assertFalse(AiGenerationScope.isActive());
    }

    private String request(){return "{\"messages\":[{\"role\":\"user\",\"content\":\"解释一下\"}]}";}
    private String completed(String text) throws Exception {
        return "{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":"
                +new ObjectMapper().writeValueAsString(text)+"}]}]}";
    }
}
