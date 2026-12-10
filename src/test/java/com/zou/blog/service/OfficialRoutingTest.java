package com.zou.blog.service;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.zou.blog.config.PreferredAiProperties;
import com.zou.blog.service.image.ArticleImageService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
class OfficialRoutingTest {
    private final ObjectMapper json=new ObjectMapper();
    private ObjectNode request(){ObjectNode out=json.createObjectNode();out.putArray("messages").addObject().put("role","user").put("content","问题");return out;}
    private PreferredAiClient client(OfficialStub official,RestTemplate rest){PreferredAiProperties p=new PreferredAiProperties();p.setApiKey("gateway-test-key");PreferredAiClient c=new PreferredAiClient(p,json,mock(ArticleImageService.class),rest,new RestTemplate(),()->1000);ReflectionTestUtils.setField(c,"officialAiClient",official.client);return c;}
    @Test void officialSuccessSkipsGateway()throws Exception{try(OfficialStub o=new OfficialStub()){o.ok("官方答案");RestTemplate rest=new RestTemplate();MockRestServiceServer mock=MockRestServiceServer.bindTo(rest).build();PreferredAiClient c=client(o,rest);assertEquals("官方答案",c.complete(request(),s->s.contains("答案")));assertEquals("gpt-6.2-astra",c.textModel());assertEquals(1,o.calls.get());mock.verify();}}
    @Test void quotaFallsBackToCodexAndThenReturnsControlToOriginal()throws Exception{try(OfficialStub o=new OfficialStub()){o.quota();RestTemplate rest=new RestTemplate();MockRestServiceServer mock=MockRestServiceServer.bindTo(rest).build();mock.expect(anything()).andRespond(withSuccess("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"Codex答案\"}}]}",MediaType.APPLICATION_JSON));mock.expect(anything()).andRespond(withStatus(HttpStatus.BAD_GATEWAY));PreferredAiClient c=client(o,rest);assertEquals("Codex答案",c.complete(request(),s->true));assertNull(c.complete(request(),s->true));assertEquals(1,o.calls.get());mock.verify();}}
    @Test void invalidDomainOutputUsesCodexButSafetyDoesNot()throws Exception{try(OfficialStub o=new OfficialStub()){o.ok("invalid");RestTemplate rest=new RestTemplate();MockRestServiceServer mock=MockRestServiceServer.bindTo(rest).build();mock.expect(anything()).andRespond(withSuccess("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"valid\"}}]}",MediaType.APPLICATION_JSON));PreferredAiClient c=client(o,rest);assertEquals("valid",c.complete(request(),"valid"::equals));o.refusal();assertThrows(com.total.ai.OfficialAiStop.class,()->c.complete(request(),s->true));mock.verify();}}

    @Test void billingAndGatewayFailureReachTheOriginalCommentClient() throws Exception {
        try(OfficialStub o=new OfficialStub()) {
            o.quota();RestTemplate gateway=new RestTemplate(),original=new RestTemplate();MockRestServiceServer codex=MockRestServiceServer.bindTo(gateway).build(),legacy=MockRestServiceServer.bindTo(original).build();
            codex.expect(anything()).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));legacy.expect(requestTo("https://zhi-api.com/v1/chat/completions")).andExpect(content().string(org.hamcrest.Matchers.containsString("gpt-6-luna"))).andRespond(withSuccess("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"legacy answer\"}}]}",MediaType.APPLICATION_JSON));
            com.zou.blog.config.AiCommentProperties settings=new com.zou.blog.config.AiCommentProperties();settings.setApiKey("unit-legacy-key");settings.setBaseUrl("https://zhi-api.com/v1");settings.setModel("gpt-6-luna");
            com.zou.blog.service.impl.aicomment.AiCommentApiClient caller=new com.zou.blog.service.impl.aicomment.AiCommentApiClient(settings,original,original,json,mock(CommentImageDataUrlResolver.class),new com.zou.blog.service.impl.aicomment.AiCommentDiagnostics(settings,json),client(o,gateway));
            Object result=caller.callUnifiedAiApi("system","Hello",java.util.Collections.emptyList(),java.util.Collections.emptyList(),null,100,0);
            assertEquals("legacy answer",ReflectionTestUtils.getField(result,"content"));assertEquals("gpt-6-luna",ReflectionTestUtils.getField(result,"model"));codex.verify();legacy.verify();assertEquals(1,o.calls.get());
        }
    }
    static final class OfficialStub implements AutoCloseable {
        final com.sun.net.httpserver.HttpServer server;
        final com.total.ai.OfficialAiClient client;
        final java.util.concurrent.atomic.AtomicInteger calls=new java.util.concurrent.atomic.AtomicInteger();
        final java.util.Queue<String> bodies=new java.util.concurrent.ConcurrentLinkedQueue<>();
        final java.util.Queue<Integer> codes=new java.util.concurrent.ConcurrentLinkedQueue<>();
        final java.util.List<String> requests=new java.util.concurrent.CopyOnWriteArrayList<>();
        OfficialStub() throws Exception {
            server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
            server.createContext("/v1/",exchange->{
                calls.incrementAndGet();java.io.ByteArrayOutputStream in=new java.io.ByteArrayOutputStream();byte[] buffer=new byte[4096];int n;
                while((n=exchange.getRequestBody().read(buffer))!=-1)in.write(buffer,0,n);requests.add(new String(in.toByteArray(),java.nio.charset.StandardCharsets.UTF_8));
                String next=bodies.poll();Integer status=codes.poll();byte[] bytes=(next==null?"{}":next).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(status==null?500:status,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();
            });server.start();
            com.total.ai.OfficialAiProperties settings=new com.total.ai.OfficialAiProperties();settings.setBaseUrl("http://127.0.0.1:"+server.getAddress().getPort()+"/v1");settings.setApiKey("test-"+java.util.UUID.randomUUID());settings.setCooldownMs(0);
            java.lang.reflect.Constructor<com.total.ai.OfficialAiClient> ctor=com.total.ai.OfficialAiClient.class.getDeclaredConstructor(com.total.ai.OfficialAiProperties.class,okhttp3.OkHttpClient.class,java.util.function.LongSupplier.class,boolean.class);ctor.setAccessible(true);
            client=ctor.newInstance(settings,new okhttp3.OkHttpClient.Builder().followRedirects(false).build(),(java.util.function.LongSupplier)()->System.nanoTime()/1000000,true);
        }
        void enqueue(int code,String body){codes.add(code);bodies.add(body);}
        void ok(String content)throws Exception{enqueue(200,"{\"status\":\"completed\",\"error\":null,\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":"+new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(content)+"}]}]}");}
        void quota(){enqueue(429,"{\"error\":{\"code\":\"insufficient_quota\",\"type\":\"insufficient_quota\"}}");}
        void refusal(){enqueue(400,"{\"error\":{\"code\":\"content_policy_violation\"}}");}
        public void close(){client.close();server.stop(0);}
    }
}
