package com.zou.blog.service;

import com.fasterxml.jackson.databind.*;
import com.zou.blog.config.*;
import com.zou.blog.service.image.ArticleImageService;
import com.total.ai.*;
import okhttp3.*;
import okhttp3.mockwebserver.*;
import okhttp3.mockwebserver.Dispatcher;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.io.*;
import java.net.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ThirdTierImageRoutingTest {
 final ObjectMapper json=new ObjectMapper();MockWebServer official,codex,legacy;
 PreferredAiClient client;OfficialAiClient first;LegacyImageClient third;ArticleImageService storage;
 LegacyImageProperties lp;PreferredAiProperties pp;byte[] png;String data;
 volatile String action="generate",firstImage="quota",secondImage="fail",thirdImage="success";AtomicInteger admissions=new AtomicInteger();
 @BeforeEach void setup()throws Exception{
  ByteArrayOutputStream out=new ByteArrayOutputStream();BufferedImage im=new BufferedImage(16,16,BufferedImage.TYPE_INT_RGB);im.setRGB(1,1,0xff0000);ImageIO.write(im,"png",out);png=out.toByteArray();data="data:image/png;base64,"+Base64.getEncoder().encodeToString(png);
  official=new MockWebServer();codex=new MockWebServer();legacy=new MockWebServer();official.start();codex.start();legacy.start();
  official.setDispatcher(new Dispatcher(){public MockResponse dispatch(RecordedRequest r){try{return r.getPath().endsWith("/responses")?response("{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":"+json.writeValueAsString(plan())+"}]}]}"):image(firstImage);}catch(Exception e){return new MockResponse().setResponseCode(500);}}});
  codex.setDispatcher(new Dispatcher(){public MockResponse dispatch(RecordedRequest r){return r.getPath().endsWith("chat/completions")?response(completion(plan())):image(secondImage);}});
  legacy.setDispatcher(new Dispatcher(){public MockResponse dispatch(RecordedRequest r){return image(thirdImage);}});
  OfficialAiProperties op=new OfficialAiProperties();op.setBaseUrl(official.url("/v1").toString());op.setApiKey("unit-"+UUID.randomUUID());
  java.lang.reflect.Constructor<OfficialAiClient> constructor=OfficialAiClient.class.getDeclaredConstructor(OfficialAiProperties.class,OkHttpClient.class,java.util.function.LongSupplier.class,boolean.class);constructor.setAccessible(true);
  first=constructor.newInstance(op,new OkHttpClient(),(java.util.function.LongSupplier)()->System.nanoTime()/1000000,true);
  pp=new PreferredAiProperties();pp.setBaseUrl(codex.url("/v1").toString());pp.setApiKey("codex-test");pp.setImageTimeoutMs(3000);pp.setReferenceImageTimeoutMs(3000);
  lp=new LegacyImageProperties();lp.setBaseUrl(legacy.url("/v1").toString());lp.setApiKey("legacy-test-secret");lp.setModel("gpt-image-2.5");lp.setTimeoutMs(3000);
  third=new LegacyImageClient(lp,json,new OkHttpClient.Builder().followRedirects(false).build(),true);
  storage=mock(ArticleImageService.class);when(storage.upload(any(byte[].class))).thenReturn("https://media.example.com/img/test.png");
  client=new PreferredAiClient(pp,json,storage,new AiCommentProperties());client.useOfficialClient(first);client.useLegacyImageClient(third);
 }
 @AfterEach void close()throws Exception{first.close();third.close();official.shutdown();codex.shutdown();legacy.shutdown();}
 String plan(){return "{\"requested\":true,\"action\":\""+action+"\",\"category\":\"safe\",\"confidence\":0.99,\"prompt\":\"Apply current user request\",\"edit_scope\":\"local\",\"preserve\":[\"background\"],\"changes\":[\"requested color\"]}";}
 String completion(String text){try{return "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":"+json.writeValueAsString(text)+"}}]}";}catch(Exception e){throw new RuntimeException(e);}}
 MockResponse response(String s){return new MockResponse().setHeader("Content-Type","application/json").setBody(s);}
 MockResponse image(String kind){
  if(kind.equals("quota"))return response("{\"error\":{\"code\":\"insufficient_quota\"}}").setResponseCode(429);
  if(kind.equals("refuse")||kind.equals("refuse200"))return response("{\"error\":{\"code\":\"content_policy_violation\"}}").setResponseCode(kind.equals("refuse")?400:200);
  if(kind.equals("fail"))return response("{}").setResponseCode(503);
  if(kind.equals("invalid"))return response("{\"data\":[{\"b64_json\":\"bm90IGltYWdl\"}]}");
  if(kind.equals("unsafe-url"))return response("{\"data\":[{\"url\":\"http://127.0.0.1/private\"}]}");
  if(kind.equals("unsafe-https-url"))return response("{\"data\":[{\"url\":\"https://127.0.0.1/private\"}]}");
  return response("{\"data\":[{\"b64_json\":\""+Base64.getEncoder().encodeToString(png)+"\"}]}");
 }
 ImageGenerationResult run(List<String> refs){return client.requestCommentImage("请按要求生成或修改图片", "previous image",refs,admissions::incrementAndGet);}
 @Test void quotaThenCodexFailureUsesThirdOnceAndStoresOnlyValidatedBytes()throws Exception{
  assertEquals(ImageGenerationResult.Status.GENERATED,run(Collections.emptyList()).getStatus());assertEquals(1,legacy.getRequestCount());assertEquals(1,admissions.get());verify(storage).upload(png);assertEquals("gpt-image-2.5",client.imageModel());
  RecordedRequest r=legacy.takeRequest();assertEquals("/v1/images/generations",r.getPath());assertEquals("Bearer legacy-test-secret",r.getHeader("Authorization"));assertEquals("gpt-image-2.5",json.readTree(r.getBody().readUtf8()).path("model").asText());
 }
 @Test void editUsesExactCurrentReferenceBytesInThirdTierMultipart()throws Exception{
  action="edit";assertEquals(ImageGenerationResult.Status.GENERATED,run(Collections.singletonList(data)).getStatus());RecordedRequest r=legacy.takeRequest();assertEquals("/v1/images/edits",r.getPath());assertTrue(r.getHeader("Content-Type").startsWith("multipart/form-data"));byte[] body=r.getBody().readByteArray();assertTrue(new String(body,java.nio.charset.StandardCharsets.ISO_8859_1).contains("name=\"image\""));assertTrue(contains(body,png));
 }
 @Test void multipleCurrentReferencesRemainSeparateMultipartParts()throws Exception{
  action="reference_generate";assertEquals(ImageGenerationResult.Status.GENERATED,run(Arrays.asList(data,data)).getStatus());String body=legacy.takeRequest().getBody().readUtf8();assertEquals(2,body.split("name=\"image\\[\\]\"",-1).length-1);
 }
 @Test void officialSuccessNeverCallsOtherImageProviders(){firstImage="success";assertEquals(ImageGenerationResult.Status.GENERATED,run(Collections.emptyList()).getStatus());assertEquals(0,codex.getRequestCount());assertEquals(0,legacy.getRequestCount());verify(storage).upload(png);}
 @Test void codexSuccessNeverCallsThird(){secondImage="success";assertEquals(ImageGenerationResult.Status.GENERATED,run(Collections.emptyList()).getStatus());assertEquals(0,legacy.getRequestCount());}
 @ParameterizedTest @ValueSource(strings={"refuse","refuse200"})void codexRefusalsNeverRouteAroundSafety(String refusal){secondImage=refusal;assertEquals(ImageGenerationResult.Status.REJECTED,run(Collections.emptyList()).getStatus());assertEquals(0,legacy.getRequestCount());verifyNoInteractions(storage);}
 @Test void officialRefusalStopsBeforeOtherProviders(){firstImage="refuse";assertEquals(ImageGenerationResult.Status.REJECTED,run(Collections.emptyList()).getStatus());assertEquals(0,codex.getRequestCount());assertEquals(0,legacy.getRequestCount());verifyNoInteractions(storage);}
 @Test void thirdRefusalIsTerminal(){thirdImage="refuse";assertEquals(ImageGenerationResult.Status.REJECTED,run(Collections.emptyList()).getStatus());verifyNoInteractions(storage);}
 @ParameterizedTest @ValueSource(strings={"fail","invalid","unsafe-url","unsafe-https-url"})void thirdFailureDoesNotPublishUnvalidatedContent(String failure){thirdImage=failure;assertEquals(ImageGenerationResult.Status.FAILED,run(Collections.emptyList()).getStatus());verifyNoInteractions(storage);}
 @Test void uploadFailureNeverRegenerates(){when(storage.upload(any())).thenThrow(new IllegalStateException("storage"));assertEquals(ImageGenerationResult.Status.FAILED,run(Collections.emptyList()).getStatus());assertEquals(1,legacy.getRequestCount());verify(storage).upload(png);}
 @Test void codexCooldownStillAllowsTheThirdTier()throws Exception{assertEquals(ImageGenerationResult.Status.GENERATED,run(Collections.emptyList()).getStatus());assertEquals(ImageGenerationResult.Status.GENERATED,run(Collections.emptyList()).getStatus());assertEquals(2,legacy.getRequestCount());int images=0;RecordedRequest r;while((r=codex.takeRequest(30,TimeUnit.MILLISECONDS))!=null)if(r.getPath().contains("/images/"))images++;assertEquals(1,images);}
 @Test void backgroundProviderReceivesTheSameThirdTier(){OfficialAiProperties disabled=new OfficialAiProperties();disabled.setEnabled(false);CommentAiProvider background=new CommentAiProvider(new AiCommentProperties(),disabled,pp,json,storage,third);try{assertEquals(ImageGenerationResult.Status.GENERATED,background.client().requestCommentImage("生成图片","",Collections.emptyList(),()->{}).getStatus());assertEquals(1,legacy.getRequestCount());}finally{background.close();}}
 @ParameterizedTest @ValueSource(strings={"127.0.0.1","10.1.2.3","169.254.169.254","100.64.0.1","198.18.0.1","::1","fc00::1"})void outputDnsCannotResolveInternalHosts(String ip)throws Exception{assertThrows(UnknownHostException.class,()->LegacyImageClient.requirePublic(InetAddress.getByName(ip)));}
 @Test void credentialsAreNotSerializedOrPrinted()throws Exception{assertFalse(json.writeValueAsString(lp).contains("legacy-test-secret"));assertFalse(lp.toString().contains("legacy-test-secret"));}
 @Test void blankImageOverridesReuseTheOriginalTextCredentialAndOrigin(){LegacyImageProperties p=new LegacyImageProperties();p.setApiKey("");p.setBaseUrl(" ");p.setFallbackApiKey("fallback-credential");p.setFallbackBaseUrl("https://zhi-api.com/v1");assertTrue(p.isConfigured());assertEquals("fallback-credential",p.getApiKey());assertEquals("https://zhi-api.com/v1",p.getBaseUrl());}
 @Test void unsupportedOptionalFieldsRetryOnceWithoutLosingEditReferences()throws Exception{
  action="edit";AtomicInteger calls=new AtomicInteger();legacy.setDispatcher(new Dispatcher(){public MockResponse dispatch(RecordedRequest r){return calls.getAndIncrement()==0?response("{\"error\":{\"message\":\"Unknown parameter quality\"}}").setResponseCode(400):image("success");}});
  assertEquals(ImageGenerationResult.Status.GENERATED,run(Collections.singletonList(data)).getStatus());assertEquals(2,legacy.getRequestCount());
  String first=legacy.takeRequest().getBody().readUtf8(),next=legacy.takeRequest().getBody().readUtf8();assertTrue(first.contains("name=\"quality\""));assertFalse(next.contains("name=\"quality\""));assertTrue(next.contains("name=\"image\""));verify(storage).upload(png);
 }
 @Test void thirdTierIsBoundedByItsOwnDeadline(){lp.setTimeoutMs(100);legacy.setDispatcher(new Dispatcher(){public MockResponse dispatch(RecordedRequest r){return image("success").setBodyDelay(500,TimeUnit.MILLISECONDS);}});long start=System.nanoTime();assertEquals(ImageGenerationResult.Status.FAILED,run(Collections.emptyList()).getStatus());assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<1500);verifyNoInteractions(storage);}
 static boolean contains(byte[] body,byte[] value){outer:for(int i=0;i<=body.length-value.length;i++){for(int j=0;j<value.length;j++)if(body[i+j]!=value[j])continue outer;return true;}return false;}
}
