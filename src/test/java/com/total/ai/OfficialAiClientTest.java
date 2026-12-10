package com.total.ai;

import com.fasterxml.jackson.databind.*;
import okhttp3.*;
import okhttp3.mockwebserver.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Function;
import static org.junit.jupiter.api.Assertions.*;

class OfficialAiClientTest {
 MockWebServer server;OfficialAiProperties props;OfficialAiClient client;ObjectMapper json=new ObjectMapper();AtomicLong clock=new AtomicLong(1000);
 final String request="{\"model\":\"old-model\",\"messages\":[{\"role\":\"user\",\"content\":\"Reply OK as JSON if requested\"}],\"max_tokens\":200,\"temperature\":0}";
 @BeforeEach void setup()throws Exception{server=new MockWebServer();server.start();props=new OfficialAiProperties();props.setBaseUrl(server.url("/v1").toString());props.setApiKey("sk-unit-not-a-real-key");props.setCooldownMs(0);client=new OfficialAiClient(props,new OkHttpClient.Builder().followRedirects(false).build(),clock::get,true);}
 @AfterEach void close()throws Exception{client.close();server.shutdown();}
 String completed(String text){try{return "{\"id\":\"resp_test\",\"status\":\"completed\",\"model\":\"gpt-6.2-astra\",\"error\":null,\"output\":[{\"type\":\"reasoning\",\"encrypted_content\":\"NEVER-PUBLISH\"},{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":"+json.writeValueAsString(text)+"}]}],\"usage\":{\"input_tokens\":11,\"output_tokens\":16,\"total_tokens\":27,\"output_tokens_details\":{\"reasoning_tokens\":9}}}";}catch(Exception e){throw new RuntimeException(e);}}
 MockResponse response(String body){return new MockResponse().setHeader("Content-Type","application/json").setBody(body);}
 @Test void officialProtocolUsesPublishedInputAndOutputCeilings() {
  OfficialAiProtocol protocol = new OfficialAiProtocol();
  com.fasterxml.jackson.databind.node.ObjectNode text = json.createObjectNode().put("max_completion_tokens", 200000);
  for (int i = 0; i < 161; i++) text.withArray("messages").addObject().put("role", "user").put("content", "hello");
  JsonNode response = protocol.responses(text, props, false);
  assertEquals(161, response.path("input").size());
  assertEquals(128000, response.path("max_output_tokens").asInt());
  assertEquals(512000000, props.getMaxRequestBytes());

  String prompt = String.join("", Collections.nCopies(32000, "菜"));
  com.fasterxml.jackson.databind.node.ObjectNode edit = json.createObjectNode().put("prompt", prompt);
  for (int i = 0; i < 16; i++) edit.withArray("images").addObject().put("image_url", "data:image/png;base64,YQ==");
  assertEquals(16, protocol.imageEdit(edit, props).path("images").size());
  edit.withArray("images").addObject().put("image_url", "data:image/png;base64,YQ==");
  assertThrows(OfficialAiStop.class, () -> protocol.imageEdit(edit, props));
  edit.put("prompt", prompt + "菜");
  assertThrows(OfficialAiStop.class, () -> protocol.image(edit, props));
 }
 @Test void successUsesFixedResponsesSchemaAndNormalizesUsage()throws Exception{
  server.enqueue(response(completed("OK")));String raw=client.text(request,3000,Function.identity());assertNotNull(raw);JsonNode result=json.readTree(raw);assertEquals("OK",result.at("/choices/0/message/content").asText());assertEquals(27,result.at("/usage/total_tokens").asInt());assertEquals(11,result.at("/usage/prompt_tokens").asInt());assertEquals(9,result.at("/usage/completion_tokens_details/reasoning_tokens").asInt());assertFalse(raw.contains("NEVER-PUBLISH"));
  RecordedRequest call=server.takeRequest();assertEquals("/v1/responses",call.getPath());assertEquals("Bearer sk-unit-not-a-real-key",call.getHeader("Authorization"));JsonNode wire=json.readTree(call.getBody().readUtf8());assertEquals("gpt-6.2-astra",wire.path("model").asText());assertEquals("max",wire.at("/reasoning/effort").asText());assertFalse(wire.path("store").asBoolean(true));assertFalse(wire.has("temperature"));assertFalse(wire.has("api_key"));assertFalse(wire.has("previous_response_id"));
 }
 @Test void invalidOutputDoesNotDisableHealthyRequestsInOfficialOnlyMode(){
  props.setFallbackEnabled(false);
  props.setCooldownMs(30000);
  server.enqueue(response("{\"status\":\"incomplete\",\"incomplete_details\":{\"reason\":\"max_output_tokens\"}}"));
  OfficialAiStop stop=assertThrows(OfficialAiStop.class,()->client.text(request,3000,Function.identity()));
  assertEquals(OfficialAiStop.Failure.OFFICIAL_OUTPUT_LIMIT,stop.getFailure());
  server.enqueue(response(completed("OK")));
  assertNotNull(client.text(request,3000,Function.identity()));
  assertEquals(2,server.getRequestCount());
 }
 @ParameterizedTest @ValueSource(strings={"insufficient_quota","billing_hard_limit_reached","billing_not_active","project_spend_limit_exceeded","organization_usage_limit_exceeded"})
 void quotaStopsBothChannelsUntilRecovery(String code)throws Exception{
  props.setQuotaCooldownMs(1000);server.enqueue(response("{\"error\":{\"type\":\"insufficient_quota\",\"code\":\""+code+"\"}}").setResponseCode(429));assertNull(client.text(request,1000,Function.identity()));assertNull(client.image("{\"prompt\":\"cat\"}",1000,Function.identity()));assertEquals(1,server.getRequestCount());clock.addAndGet(1001);server.enqueue(response(completed("recovered")));assertNotNull(client.text(request,1000,Function.identity()));
 }
 @Test void rateLimitIsNotBillingExhaustionAndDoesNotDisableImages()throws Exception{
  props.setCooldownMs(1000);server.enqueue(response("{\"error\":{\"type\":\"rate_limit_error\",\"code\":\"rate_limit_exceeded\"}}").setResponseCode(429));assertNull(client.text(request,1000,Function.identity()));server.enqueue(response("{\"data\":[{\"b64_json\":\"image\"}]}"));assertNotNull(client.image("{\"prompt\":\"cat\"}",1000,Function.identity()));assertEquals(2,server.getRequestCount());
 }
 @ParameterizedTest @ValueSource(ints={401,403,404,500,502,503})void availabilityFailuresPermitConfiguredFallback(int code){server.enqueue(response("{\"error\":{\"code\":\"upstream_error\"}}").setResponseCode(code));assertNull(client.text(request,1000,Function.identity()));}
 @ParameterizedTest @ValueSource(strings={"content_policy_violation","moderation_blocked","content_filter","model_refusal"})void safetyErrorsAreTerminal(String code){server.enqueue(response("{\"error\":{\"code\":\""+code+"\"}}").setResponseCode(400));assertEquals(OfficialAiStop.Kind.REFUSAL,assertThrows(OfficialAiStop.class,()->client.text(request,1000,Function.identity())).getKind());}
 @Test void messageRefusalCannotBeConvertedToAnAvailabilityFallback(){server.enqueue(response("{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"refusal\",\"refusal\":\"No\"}]}]}"));assertThrows(OfficialAiStop.class,()->client.text(request,1000,Function.identity()));}
 @Test void filteredIncompleteIsTerminal(){server.enqueue(response("{\"status\":\"incomplete\",\"incomplete_details\":{\"reason\":\"content_filter\"}}"));assertThrows(OfficialAiStop.class,()->client.text(request,1000,Function.identity()));}
 @ParameterizedTest @ValueSource(strings={"{}","not json","{\"status\":\"incomplete\",\"output\":[]}","{\"status\":\"completed\",\"output\":[]}"})void invalidOrIncompleteResultsPermitFallback(String body){server.enqueue(response(body));assertNull(client.text(request,1000,Function.identity()));}
 @Test void domainValidationRunsBeforePrimaryIsAccepted(){server.enqueue(response(completed("not allowed")));assertNull(client.text(request,1000,raw->{throw new IllegalArgumentException("wrong domain");}));}
 @Test void requestSizeAndOriginsAreEnforcedBeforeSending()throws Exception{
  props.setBaseUrl("https://evil.invalid/v1");assertThrows(OfficialAiStop.class,()->client.text(request,1000,Function.identity()));assertEquals(0,server.getRequestCount());props.setBaseUrl(server.url("/v1").toString());props.setMaxRequestBytes(1024);assertThrows(OfficialAiStop.class,()->client.text(request+String.join("",Collections.nCopies(1500,"x")),1000,Function.identity()));
 }
 @Test void imagesUseNewModelAndDoNotSendLegacyResponseFormat()throws Exception{
  server.enqueue(response("{\"data\":[{\"b64_json\":\"abc\"}]}"));assertNotNull(client.image("{\"prompt\":\"cat\",\"model\":\"untrusted\",\"response_format\":\"url\"}",1000,Function.identity()));JsonNode wire=json.readTree(server.takeRequest().getBody().readUtf8());assertEquals("gpt-image-2.6-sunburst",wire.path("model").asText());assertEquals("max",wire.path("quality").asText());assertEquals("high",wire.path("complexity").asText());assertEquals(1,wire.path("n").asInt());assertEquals("png",wire.path("output_format").asText());assertFalse(wire.has("response_format"));
 }
 @Test void nativePublicSummaryUsesMaxDespiteOldOverridesAndPreventsReplay()throws Exception{
  String body=request.substring(0,request.length()-1)+",\"official_reasoning_effort\":\"xhigh\",\"official_reasoning_summary\":true}";
  String summary=event("response.reasoning_summary_text.delta","\"delta\":\"Verified\"");
  server.enqueue(new MockResponse().setBody(summary));
  List<String> chunks=new ArrayList<>();
  OfficialAiStop stop=assertThrows(OfficialAiStop.class,()->client.stream(body,1000,x->fail("no final text"),chunks::add,Function.identity()));
  assertEquals(OfficialAiStop.Kind.PARTIAL_STREAM,stop.getKind());assertEquals(Collections.singletonList("Verified"),chunks);
  JsonNode wire=json.readTree(server.takeRequest().getBody().readUtf8());
  assertEquals("max",wire.at("/reasoning/effort").asText());assertEquals("auto",wire.at("/reasoning/summary").asText());
 }
 @Test void summarySnapshotsOnlyFillMissingTextAndNeverExposeOpaqueReasoning() throws Exception {
    com.fasterxml.jackson.databind.node.ObjectNode finalResponse = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(completed("answer"));
    com.fasterxml.jackson.databind.node.ObjectNode item = (com.fasterxml.jackson.databind.node.ObjectNode) finalResponse.path("output").get(0);
    item.putArray("summary").addObject().put("type","summary_text").put("text","public one");
    item.withArray("summary").addObject().put("type","summary_text").put("text","public two");
    String frames = event("response.reasoning_summary_text.delta","\"output_index\":0,\"summary_index\":0,\"delta\":\"public \"")
            + event("response.reasoning_summary_text.done","\"output_index\":0,\"summary_index\":0,\"text\":\"public one\"")
            + event("response.reasoning_summary_part.done","\"output_index\":0,\"summary_index\":0,\"part\":{\"type\":\"summary_text\",\"text\":\"public one\"}")
            + event("response.output_text.delta","\"delta\":\"answer\"")
            + event("response.completed","\"response\":" + finalResponse);
    String body=request.substring(0,request.length()-1)+",\"official_reasoning_summary\":true}";
    server.enqueue(new MockResponse().setBody(frames));
    StringBuilder explanation=new StringBuilder();
    String result=client.stream(body,3000,part->{},explanation::append,Function.identity());
    assertEquals("public one\n\npublic two",explanation.toString());
    assertFalse(result.contains("encrypted_content"));
    server.enqueue(response(finalResponse.toString()));
    JsonNode sync=json.readTree(client.text(body,3000,Function.identity()));
    assertEquals("public one\n\npublic two",sync.at("/choices/0/message/official_reasoning_summary_text").asText());
    server.enqueue(new MockResponse().setBody(frames));
    client.stream(request,3000,part->{},part->fail("opt out must suppress summaries"),Function.identity());
 }
 @Test void imageUserErrorIsExplicitAndDoesNotDisableValidRequests() {
  server.enqueue(response("{\"error\":{\"type\":\"image_generation_user_error\",\"code\":\"invalid_value\",\"param\":\"size\",\"message\":\"private upstream detail\"}}").setResponseCode(400));
  ImageOperationException failure=assertThrows(ImageOperationException.class,()->client.generateMedia("{\"prompt\":\"cat\",\"output_format\":\"gif\",\"size\":\"256x256\",\"frame_count\":5}",1000,false));
  assertFalse(failure.isTemporary());assertTrue(failure.getMessage().contains("图片尺寸"));assertFalse(failure.getMessage().contains("private"));
  server.enqueue(response("{\"data\":[{\"b64_json\":\"abc\"}]}"));
  assertNotNull(client.image("{\"prompt\":\"cat\"}",1000,Function.identity()));assertEquals(2,server.getRequestCount());
 }
 @Test void visionInputIsConvertedToResponsesImagePart()throws Exception{
  server.enqueue(response(completed("red")));String body="{\"messages\":[{\"role\":\"user\",\"content\":[{\"type\":\"text\",\"text\":\"color?\"},{\"type\":\"image_url\",\"image_url\":{\"url\":\"data:image/png;base64,YQ==\",\"detail\":\"high\"}}]}]}";assertNotNull(client.text(body,1000,Function.identity()));JsonNode wire=json.readTree(server.takeRequest().getBody().readUtf8());assertEquals("input_image",wire.at("/input/0/content/1/type").asText());
 }
 @ParameterizedTest @ValueSource(strings={"http://example.com/a.png","https://127.0.0.1/a.png","https://169.254.169.254/a.png","https://localhost/a.png","data:image/svg+xml;base64,YQ=="})void unsafeVisionInputsNeverReachAnyProvider(String url){String body="{\"messages\":[{\"role\":\"user\",\"content\":[{\"type\":\"image_url\",\"image_url\":{\"url\":\""+url+"\"}}]}]}";assertThrows(OfficialAiStop.class,()->client.text(body,1000,Function.identity()));assertEquals(0,server.getRequestCount());}
 String event(String type,String fields){return "event: "+type+"\ndata: {\"type\":\""+type+"\""+(fields.isEmpty()?"":","+fields)+"}\n\n";}
 @Test void streamEmitsIncrementallyAndRequiresCompletedSnapshot()throws Exception{
  String stream=event("response.output_text.delta","\"delta\":\"A\"")+event("response.output_text.delta","\"delta\":\"B\"")+event("response.completed","\"response\":"+completed("AB"));server.enqueue(new MockResponse().setHeader("Content-Type","text/event-stream").setBody(stream).throttleBody(90,50,TimeUnit.MILLISECONDS));List<String> chunks=new CopyOnWriteArrayList<>();String raw=client.stream(request,5000,chunks::add,Function.identity());assertNotNull(raw);assertEquals(Arrays.asList("A","B"),chunks);assertFalse(raw.contains("NEVER-PUBLISH"));
 }
 @Test void longStreamUsesItsOwnDeadlineInsteadOfShortTextTimeout(){
  props.setTextTimeoutMs(100);props.setStreamTimeoutMs(3000);
  String wire=event("response.output_text.delta","\"delta\":\"OK\"")+event("response.completed","\"response\":"+completed("OK"));
  server.enqueue(new MockResponse().setHeader("Content-Type","text/event-stream").setBody(wire).setBodyDelay(400,TimeUnit.MILLISECONDS));
  assertNotNull(client.stream(request,2500,x->{},Function.identity()));
 }
 @Test void streamErrorBeforeContentAllowsFallback(){server.enqueue(new MockResponse().setBody(event("error","\"code\":\"insufficient_quota\",\"type\":\"error\"")));assertNull(client.stream(request,1000,x->fail("must not emit"),Function.identity()));}
 @Test void disconnectedStreamAfterOutputCannotRestart(){server.enqueue(new MockResponse().setBody(event("response.output_text.delta","\"delta\":\"partial\"")));List<String> chunks=new ArrayList<>();OfficialAiStop stop=assertThrows(OfficialAiStop.class,()->client.stream(request,1000,chunks::add,Function.identity()));assertEquals(OfficialAiStop.Kind.PARTIAL_STREAM,stop.getKind());assertEquals(Collections.singletonList("partial"),chunks);}
 @Test void timeoutIsBoundedAndDoesNotExposeOriginalErrors(){server.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));long start=System.nanoTime();assertNull(client.text(request,100,Function.identity()));assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<1000);}
 @Test void propertiesCannotSerializeCredentials()throws Exception{props.setProxyToken("private-proxy-token-secret");String text=json.writeValueAsString(props);assertFalse(text.contains("sk-unit-not-a-real-key"));assertFalse(text.contains("private-proxy-token-secret"));assertFalse(props.toString().contains("sk-unit"));}
 @Test void toolsAndToolHistoryMapToResponsesAndBack()throws Exception{
  String body="{\"messages\":[{\"role\":\"user\",\"content\":\"use echo\"},{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"call_old\",\"function\":{\"name\":\"echo\",\"arguments\":\"{}\"}}]},{\"role\":\"tool\",\"tool_call_id\":\"call_old\",\"content\":\"done\"}],\"tools\":[{\"type\":\"function\",\"function\":{\"name\":\"echo\",\"parameters\":{\"type\":\"object\"}}}]}";
  server.enqueue(response("{\"status\":\"completed\",\"output\":[{\"type\":\"function_call\",\"call_id\":\"call_new\",\"name\":\"echo\",\"arguments\":\"{}\"}]}"));JsonNode result=json.readTree(client.text(body,1000,Function.identity()));assertEquals("tool_calls",result.at("/choices/0/finish_reason").asText());assertEquals("echo",result.at("/choices/0/message/tool_calls/0/function/name").asText());JsonNode wire=json.readTree(server.takeRequest().getBody().readUtf8());assertEquals("function",wire.at("/tools/0/type").asText());assertEquals("function_call_output",wire.at("/input/2/type").asText());
 }
 @Test void assistantImageHistoryBecomesReadonlyImageEvidenceWithoutLosingAssistantRole()throws Exception {
  String body="{\"messages\":[{\"role\":\"assistant\",\"content\":[{\"type\":\"text\",\"text\":\"Generated image\"},{\"type\":\"image_url\",\"image_url\":{\"url\":\"data:image/png;base64,YQ==\"}}]},{\"role\":\"user\",\"content\":\"Scared me\"}]}";
  server.enqueue(response(completed("Reply")));assertNotNull(client.text(body,2000,Function.identity()));JsonNode wire=json.readTree(server.takeRequest().getBody().readUtf8());
  assertEquals("assistant",wire.at("/input/0/role").asText());assertEquals("output_text",wire.at("/input/0/content/0/type").asText());assertEquals("user",wire.at("/input/1/role").asText());assertEquals("input_image",wire.at("/input/1/content/1/type").asText());assertEquals("Scared me",wire.at("/input/2/content/0/text").asText());
 }
 @Test void invalidAssistantImageUrlsRemainTerminal(){String body="{\"messages\":[{\"role\":\"assistant\",\"content\":[{\"type\":\"image_url\",\"image_url\":{\"url\":\"https://127.0.0.1/private.png\"}}]}]}";assertThrows(OfficialAiStop.class,()->client.text(body,1000,Function.identity()));assertEquals(0,server.getRequestCount());}
 @Test void imageEditsUseTheEditEndpointAndPreserveReferenceBytes()throws Exception{
  server.enqueue(response("{\"data\":[{\"b64_json\":\"pixels\"}]}"));
  assertNotNull(client.editImage("{\"prompt\":\"change background\",\"images\":[{\"image_url\":\"data:image/png;base64,YQ==\"}]}",1000,Function.identity()));
  RecordedRequest r=server.takeRequest();assertEquals("/v1/images/edits",r.getPath());JsonNode wire=json.readTree(r.getBody().readUtf8());assertEquals("data:image/png;base64,YQ==",wire.at("/images/0/image_url").asText());assertEquals("gpt-image-2.6-sunburst",wire.path("model").asText());assertEquals("max",wire.path("quality").asText());assertEquals("high",wire.path("complexity").asText());assertFalse(wire.has("response_format"));
 }
 @Test void editingRequiresValidatedInlineReferencesBeforeNetwork(){
  for(String refs:Arrays.asList("[]","[{\"image_url\":\"https://127.0.0.1/x.png\"}]","[{\"image_url\":\"data:image/svg+xml;base64,YQ==\"}]"))assertThrows(OfficialAiStop.class,()->client.editImage("{\"prompt\":\"edit\",\"images\":"+refs+"}",1000,Function.identity()));
  assertEquals(0,server.getRequestCount());
 }

 @ParameterizedTest @ValueSource(strings={"https://api.openai.com/v1","https://api.openai.com/v1/"})
 void onlyPinnedOfficialOriginsPassValidation(String url)throws Exception{
  props.setBaseUrl(url);java.lang.reflect.Method m=OfficialAiClient.class.getDeclaredMethod("validateOrigin");m.setAccessible(true);m.invoke(client);
 }
 @ParameterizedTest @ValueSource(strings={"https://api.ai.example.invalid.evil.invalid/v1","http://api.ai.example.invalid/v1","https://api.ai.example.invalid:444/v1","https://user@api.ai.example.invalid/v1","https://api.ai.example.invalid/v1?target=evil","https://api.ai.example.invalid/v1#x","https://api.ai.example.invalid/v1/responses"})
 void relayLookalikesAndUrlOverridesNeverSend(String url){props.setBaseUrl(url);assertThrows(OfficialAiStop.class,()->client.text(request,1000,Function.identity()));assertEquals(0,server.getRequestCount());}

}
