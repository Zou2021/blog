package com.zou.blog.service;

import com.fasterxml.jackson.databind.*;
import com.zou.blog.config.*;
import com.zou.blog.service.image.ArticleImageService;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import java.util.*;
import java.io.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class SemanticImageRoutingTest {
 final ObjectMapper json=new ObjectMapper();
 private static final String SCHOOL_HISTORY = "用户留言：生成一张2016年左右一群学生蹲在衡阳县五中校门口吃卤粉的图片，要真实。\n助手留言：上一轮生成图片。";
 private static final String SCHOOL_FOLLOW_UP = "你要先去网上搜索五中真实校门，重新生成";
 static byte[] png()throws Exception{ByteArrayOutputStream out=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(8,6,BufferedImage.TYPE_INT_RGB),"png",out);return out.toByteArray();}
 static String reference()throws Exception{return "data:image/png;base64,"+Base64.getEncoder().encodeToString(png());}
 String policy(String action)throws Exception{return json.createObjectNode().put("requested",!action.equals("none")).put("action",action).put("edit_scope","local").<com.fasterxml.jackson.databind.node.ObjectNode>set("preserve",json.createArrayNode()).<com.fasterxml.jackson.databind.node.ObjectNode>set("changes",json.createArrayNode().add("执行本次用户要求的修改")).put("category","safe").put("confidence",.99).put("prompt",action.equals("none")?"":"根据当前用户要求进行创作，保留指定参考特征").toString();}
 String completion(String text)throws Exception{return "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":"+json.writeValueAsString(text)+"}}]}";}
 String pixels()throws Exception{return "{\"data\":[{\"b64_json\":\""+Base64.getEncoder().encodeToString(png())+"\"}]}";}
 static class Fixture {
  final RestTemplate text=new RestTemplate(),images=new RestTemplate();final MockRestServiceServer textMock=MockRestServiceServer.bindTo(text).build(),imageMock=MockRestServiceServer.bindTo(images).build();
  final ArticleImageService storage=mock(ArticleImageService.class);final PreferredAiClient client;
  Fixture(OfficialRoutingTest.OfficialStub official){PreferredAiProperties p=new PreferredAiProperties();p.setApiKey("unit-gateway");p.setCooldownMs(0);client=new PreferredAiClient(p,new ObjectMapper(),storage,text,images,()->1000);if(official!=null)client.useOfficialClient(official.client);when(storage.upload(any(byte[].class))).thenReturn("https://media.example.com/img/unit-result.png");}
 }
 @Test void ambiguousThreadPlansNeverFetchOrSpendOnAnUncertainReference() throws Exception {
  try (OfficialRoutingTest.OfficialStub official = new OfficialRoutingTest.OfficialStub()) {
   Fixture fixture = new Fixture(official);
   com.fasterxml.jackson.databind.node.ObjectNode uncertain =
       (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(policy("edit"));
   uncertain.remove(Arrays.asList("edit_scope", "preserve", "changes"));
   uncertain.put("confidence", .55).put("prompt", "");
   official.ok(uncertain.toString());
   ImageGenerationResult result = fixture.client.requestThreadImage("按刚才那张再改一下",
       "候选图片 1：来自留言 38", 1,
       () -> { throw new AssertionError("uncertain plans must not read the image"); },
       count -> { throw new AssertionError("uncertain plans must not spend quota"); });
   assertEquals(ImageGenerationResult.Status.NEEDS_REFERENCE, result.getStatus());
   assertEquals(1, official.calls.get());
   verifyNoInteractions(fixture.storage);
  }
 }

 @Test void linkedSchoolGateFollowUpSearchesBeforeRemakingAndNeverUsesTheOldAiImage() throws Exception {
  try (OfficialRoutingTest.OfficialStub official = new OfficialRoutingTest.OfficialStub()) {
   Fixture fixture = new Fixture(official);
   com.fasterxml.jackson.databind.node.ObjectNode intent = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(policy("edit"));
   // Regression case: the first pass thinks a reference is missing, as on the original thread.
   intent.put("needs_clarification", true).put("prompt", "");
   official.ok(intent.toString());
   String grounded = "2016年左右，学生蹲在衡阳县五中校门口吃卤粉，仿古门楼与资料照片一致。";
   official.enqueue(200, searchResponse(true, true, true, grounded));
   official.enqueue(200, pixels());
   java.util.concurrent.atomic.AtomicInteger charged = new java.util.concurrent.atomic.AtomicInteger();

   ImageGenerationResult result = fixture.client.requestThreadImage(SCHOOL_FOLLOW_UP, SCHOOL_HISTORY, 1,
       () -> { throw new AssertionError("the previous AI image is not the real school gate"); }, charged::addAndGet);

   assertEquals(ImageGenerationResult.Status.GENERATED, result.getStatus());
   assertEquals("generate", result.getAction());
   assertTrue(result.getMessage().contains("场景示意图"));
   assertEquals(1, charged.get());
   assertEquals(3, official.calls.get());
   JsonNode research = json.readTree(official.requests.get(1));
   assertEquals("web_search", research.at("/tools/0/type").asText());
   assertEquals("required", research.path("tool_choice").asText());
   assertTrue(research.at("/input/1/content/0/text").asText().contains("学生蹲在衡阳县五中校门口吃卤粉"));
   JsonNode image = json.readTree(official.requests.get(2));
   assertEquals(grounded, image.path("prompt").asText());
   assertFalse(image.has("images"));
   verify(fixture.storage).upload(any(byte[].class));
  }
 }

 @Test void searchWithoutVisualEvidenceDoesNotGenerateOrSpendImageQuota() throws Exception {
  for (int variant = 0; variant < 3; variant++) {
   try (OfficialRoutingTest.OfficialStub official = new OfficialRoutingTest.OfficialStub()) {
    Fixture fixture = new Fixture(official);
    com.fasterxml.jackson.databind.node.ObjectNode intent = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(policy("generate"));
    intent.put("web_reference_query", "衡阳县第五中学 2016年校门");
    official.ok(intent.toString());
    official.enqueue(200, searchResponse(variant != 0, variant != 1, variant != 2,
        "模型声称查到了，可是在正文里自己写的 https://example.org/unsupported 不能作为证据。"));

    ImageGenerationResult result = fixture.client.requestThreadImage(SCHOOL_FOLLOW_UP, SCHOOL_HISTORY, 1,
        () -> { throw new AssertionError("must not read the old image"); },
        count -> { throw new AssertionError("must not charge quota without evidence"); });

    assertEquals(ImageGenerationResult.Status.NEEDS_REFERENCE, result.getStatus());
    assertTrue(result.getMessage().contains("衡阳县第五中学"));
    assertTrue(result.getMessage().contains("照片或资料链接"));
    assertEquals(2, official.calls.get());
    verifyNoInteractions(fixture.storage);
   }
  }
 }

 @Test void ordinaryRegenerationDoesNotSearchTheWeb() throws Exception {
  try (OfficialRoutingTest.OfficialStub official = new OfficialRoutingTest.OfficialStub()) {
   Fixture fixture = new Fixture(official);
   official.ok(policy("generate"));
   official.enqueue(200, pixels());

   ImageGenerationResult result = fixture.client.requestThreadImage("不用上网搜索，照前面的场景重新生成",
       SCHOOL_HISTORY, 1, () -> { throw new AssertionError("must not load the old image"); }, count -> {});

   assertEquals(ImageGenerationResult.Status.GENERATED, result.getStatus());
   assertEquals(2, official.calls.get());
   assertFalse(official.requests.get(0).contains("\"tools\""));
   assertNull(result.getMessage());
  }
 }

 @Test void requestedLocalEditUsesBothOriginalPixelsAndVerifiedWebDetails() throws Exception {
  try (OfficialRoutingTest.OfficialStub official = new OfficialRoutingTest.OfficialStub()) {
   Fixture fixture = new Fixture(official);
   com.fasterxml.jackson.databind.node.ObjectNode intent = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(policy("edit"));
   intent.put("web_reference_query", "衡阳县第五中学校门").put("keep_previous_pixels", true);
   official.ok(intent.toString());
   String evidence = "资料中可确认的入口细节";
   official.enqueue(200, searchResponse(true, true, true, evidence));
   official.ok(policy("edit"));
   official.enqueue(200, pixels());
   String original = reference();

   ImageGenerationResult result = fixture.client.requestThreadImage("先去网上查校门，只改原图里的校门，其他都保留",
       SCHOOL_HISTORY, 1, () -> Collections.singletonList(original), count -> {});

   assertEquals(ImageGenerationResult.Status.GENERATED, result.getStatus());
   assertEquals("edit", result.getAction());
   JsonNode editPlan = json.readTree(official.requests.get(2));
   assertFalse(editPlan.at("/input/0/content/0/text").asText().contains(evidence));
   assertEquals(evidence, json.readTree(editPlan.at("/input/1/content/0/text").asText())
       .path("verified_web_reference").asText());
   assertEquals(original, json.readTree(official.requests.get(3)).at("/images/0/image_url").asText());
  }
 }

 private String searchResponse(boolean completed, boolean nativeCitation, boolean verified, String instructions) {
  String text = json.createObjectNode().put("verified", verified).put("image_instructions", instructions).toString();
  com.fasterxml.jackson.databind.node.ArrayNode output = json.createArrayNode();
  if (completed) output.addObject().put("type", "web_search_call").put("status", "completed");
  com.fasterxml.jackson.databind.node.ObjectNode part = output.addObject().put("type", "message")
      .putArray("content").addObject().put("type", "output_text").put("text", text);
  if (nativeCitation) {
   part.putArray("annotations").addObject().put("type", "url_citation")
       .put("url", "https://example.org/archives/school").put("start_index", 10).put("end_index", 12);
  }
  return json.createObjectNode().put("status", "completed").set("output", output).toString();
 }

 @Test void threadImageEditReservesOutputForBothAnalysisStages() throws Exception {
  try (OfficialRoutingTest.OfficialStub official = new OfficialRoutingTest.OfficialStub()) {
   Fixture fixture = new Fixture(official);
   official.ok(policy("edit"));
   official.ok(policy("edit"));
   official.enqueue(200, pixels());
   String sourceImage = reference();

   ImageGenerationResult result = fixture.client.requestThreadImage(
       "经济、装备、评分、总人头数这些都得跟着变化啊",
       "上一条回复包含比赛面板图片", 1,
       () -> Collections.singletonList(sourceImage), count -> {});

   assertEquals(ImageGenerationResult.Status.GENERATED, result.getStatus());
   assertEquals(3, official.calls.get());
   JsonNode intent = json.readTree(official.requests.get(0));
   JsonNode editPlan = json.readTree(official.requests.get(1));
   assertEquals(24_576, intent.path("max_output_tokens").asInt());
   assertEquals(24_576, editPlan.path("max_output_tokens").asInt());
   assertFalse(official.requests.get(0).contains("data:image/"));
   assertTrue(official.requests.get(1).contains("data:image/"));
   assertEquals(sourceImage, json.readTree(official.requests.get(2)).at("/images/0/image_url").asText());
   verify(fixture.storage, times(1)).upload(any(byte[].class));
  }
 }

 @Test void articlePictureReceivesAuthoritativeContextOnlyWhenThePlanRequestsIt() throws Exception {
  try (OfficialRoutingTest.OfficialStub official = new OfficialRoutingTest.OfficialStub()) {
   Fixture fixture = new Fixture(official);
   com.zou.blog.model.domain.ArticleCustom article = new com.zou.blog.model.domain.ArticleCustom();
   article.setId(42);
   article.setArticleTitle("发布记录");
   article.setArticleStatus(0);
   article.setArticleContentMd("## 第三节\n备份标记 DEPLOY_FACT 后才切换服务。");
   ArticleService articles = mock(ArticleService.class);
   when(articles.findByArticleId(42)).thenReturn(article);
   ArticleAiContextService service = new ArticleAiContextService();
   org.springframework.test.util.ReflectionTestUtils.setField(service, "articleService", articles);
   org.springframework.test.util.ReflectionTestUtils.setField(service, "articleContextFormatter", new ArticleContextFormatter());
   ArticleAiContextService.ArticleAiContext context = service.load(42);
   List<Map<String,String>> history = Collections.singletonList(Collections.singletonMap("content", "EARLIER_VISUAL"));
   official.ok(policy("none"));
   assertEquals(ImageGenerationResult.Status.NOT_REQUESTED,
       fixture.client.requestArticleImage("第三节讲了什么？", context, history, count -> {}).getStatus());
   com.fasterxml.jackson.databind.node.ObjectNode first =
       (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(policy("generate"));
   first.put("context_source", "article_and_history").put("prompt", "");
   official.ok(first.toString());
   com.fasterxml.jackson.databind.node.ObjectNode second =
       (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(policy("generate"));
   second.put("prompt", "画出先备份 DEPLOY_FACT、再切换服务的流程");
   official.ok(second.toString());
   official.enqueue(200, pixels());
   assertEquals(ImageGenerationResult.Status.GENERATED,
       fixture.client.requestArticleImage("按第三节和刚才的构想画一张图", context, history, count -> {}).getStatus());
   assertFalse(official.requests.get(0).contains("DEPLOY_FACT"));
   assertFalse(official.requests.get(1).contains("EARLIER_VISUAL"));
   assertTrue(official.requests.get(2).contains("DEPLOY_FACT"));
   assertTrue(official.requests.get(2).contains("EARLIER_VISUAL"));
   assertTrue(official.requests.get(2).contains("confirmed_action"));
   assertTrue(json.readTree(official.requests.get(3)).path("prompt").asText().contains("再切换服务"));
  }
 }
 @Test void uploadedReferencesReallyReachOfficialEditAndReferenceGeneration()throws Exception{
  for(String action:Arrays.asList("edit","reference_generate"))try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
   Fixture f=new Fixture(o);o.ok(policy(action));o.enqueue(200,pixels());
   ImageGenerationResult result=f.client.requestCommentImage("请根据图片处理", "",Arrays.asList(reference(),reference()));
   assertEquals(ImageGenerationResult.Status.GENERATED,result.getStatus());assertEquals(action,result.getAction());assertEquals("gpt-image-2.6-sunburst",f.client.imageModel());
   JsonNode sent=json.readTree(o.requests.get(1));assertEquals(2,sent.path("images").size());assertEquals(reference(),sent.at("/images/0/image_url").asText());assertFalse(sent.has("response_format"));f.textMock.verify();f.imageMock.verify();
  }
 }
 @Test void redrawAndRestyleAreExplicitlyDifferentFromLocalEdits()throws Exception{
  for(String scope:Arrays.asList("local","restyle","redraw"))try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
   Fixture f=new Fixture(o);o.ok(((com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(policy("edit"))).put("edit_scope",scope).put("prompt","按用户明确保留要求处理，重新安排自然光和人物姿态").toString());o.enqueue(200,pixels());
   assertEquals(ImageGenerationResult.Status.GENERATED,f.client.requestCommentImage("根据当前要求改图","原主题",Collections.singletonList(reference())).getStatus());
   JsonNode sent=json.readTree(o.requests.get(1));assertEquals(reference(),sent.at("/images/0/image_url").asText());String prompt=sent.path("prompt").asText();
   assertTrue(prompt.contains("执行本次用户要求的修改"));assertFalse(prompt.contains("整体重做："));assertFalse(prompt.contains("整体风格转换："));assertTrue(prompt.contains("重新安排自然光和人物姿态"));
  }
 }
 @Test void missingOrUnknownSemanticEditScopeCannotSilentlyBecomeAMinorEdit()throws Exception{
  for(String scope:Arrays.asList("","unknown"))try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
   Fixture f=new Fixture(o);o.ok(((com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(policy("edit"))).put("edit_scope",scope).toString());
   f.textMock.expect(anything()).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
   assertEquals(ImageGenerationResult.Status.FAILED,f.client.requestCommentImage("不满意，重新生成","原图",Collections.singletonList(reference())).getStatus());verifyNoInteractions(f.storage);f.textMock.verify();f.imageMock.verify();
  }
 }
 @Test void editPlanIsUserSpecificRatherThanAProgrammedVisualStyle()throws Exception{
  for(String change:Arrays.asList("使用鲜艳夸张的扁平矢量海报表现","保持构图，只降低背景饱和度"))try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
   Fixture f=new Fixture(o);com.fasterxml.jackson.databind.node.ObjectNode plan=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(policy("edit"));plan.put("edit_scope","redraw");plan.put("prompt","本次专属方案");plan.set("preserve",json.createArrayNode().add("保留用户指定的角色关系"));plan.set("changes",json.createArrayNode().add(change));o.ok(plan.toString());o.enqueue(200,pixels());
   assertEquals(ImageGenerationResult.Status.GENERATED,f.client.requestCommentImage("按本次要求处理","参考素材",Collections.singletonList(reference())).getStatus());
   assertEquals("本次专属方案\n保留要求：保留用户指定的角色关系\n修改要求："+change,json.readTree(o.requests.get(1)).path("prompt").asText());
  }
 }
 @Test void incompleteOrMalformedChangePlansCannotSpendImageCalls()throws Exception{
  for(String field:Arrays.asList("preserve","changes"))try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
   Fixture f=new Fixture(o);com.fasterxml.jackson.databind.node.ObjectNode plan=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(policy("edit"));plan.remove(field);o.ok(plan.toString());f.textMock.expect(anything()).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
   assertEquals(ImageGenerationResult.Status.FAILED,f.client.requestCommentImage("请修改图片","参考",Collections.singletonList(reference())).getStatus());verifyNoInteractions(f.storage);f.imageMock.verify();f.textMock.verify();
  }
 }
 @Test void independentNewImageDoesNotReusePreviousPicture()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
  Fixture f=new Fixture(o);o.ok(policy("generate"));o.enqueue(200,pixels());assertEquals("generate",f.client.requestCommentImage("另外画一幅海边，不参考旧图","旧图",Collections.singletonList(reference())).getAction());assertFalse(json.readTree(o.requests.get(1)).has("images"));
 }}
 @Test void commentsAndImageUnderstandingNeverSpendImageQuota()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
  Fixture f=new Fixture(o);for(String text:Arrays.asList("这张图不错","不要改图了","这张图里有几个人","我只是引用：重新生成")){o.ok(policy("none"));assertEquals(ImageGenerationResult.Status.NOT_REQUESTED,f.client.requestCommentImage(text,"历史",Collections.singletonList(reference())).getStatus());}assertEquals(4,o.calls.get());verifyNoInteractions(f.storage);
 }}
 @Test void missingReferenceAsksForTheImageInsteadOfInventingOne()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
  Fixture f=new Fixture(o);o.ok(policy("edit"));assertEquals(ImageGenerationResult.Status.NEEDS_REFERENCE,f.client.requestCommentImage("帮我把照片调亮","",Collections.emptyList()).getStatus());assertEquals(1,o.calls.get());verifyNoInteractions(f.storage);
 }}
 @Test void quotaAndImageOutageBothUseRealMultipartEditingWithOriginalBytes()throws Exception{
  for(boolean quota:Arrays.asList(true,false))try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
   Fixture f=new Fixture(o);byte[] expected=png();if(quota){o.quota();f.textMock.expect(anything()).andRespond(withSuccess(completion(policy("edit")),MediaType.APPLICATION_JSON));}else{o.ok(policy("edit"));o.enqueue(503,"{}");}
   f.imageMock.expect(requestTo("https://ai.example.invalid/v1/images/edits")).andExpect(r->{assertTrue(r.getHeaders().getContentType().toString().startsWith("multipart/form-data"));byte[] raw=((org.springframework.mock.http.client.MockClientHttpRequest)r).getBodyAsBytes();String body=new String(raw,java.nio.charset.StandardCharsets.ISO_8859_1);assertTrue(body.contains("name=\"image[]\""));assertTrue(body.contains("reference-0.png"));assertTrue(body.contains(new String(expected,java.nio.charset.StandardCharsets.ISO_8859_1)));}).andRespond(withSuccess(pixels(),MediaType.APPLICATION_JSON));
   ImageGenerationResult result=f.client.requestCommentImage("一股豆包味，重新生成","原图",Collections.singletonList(reference()));assertEquals(ImageGenerationResult.Status.GENERATED,result.getStatus());assertEquals("gpt-image-2-codex",f.client.imageModel());f.textMock.verify();f.imageMock.verify();
  }
 }
 @Test void totalImageOutageNeverSilentlyCallsTextToImage()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
  Fixture f=new Fixture(o);o.ok(policy("edit"));o.enqueue(503,"{}");f.imageMock.expect(requestTo("https://ai.example.invalid/v1/images/edits")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));assertEquals(ImageGenerationResult.Status.FAILED,f.client.requestCommentImage("重新生成","原图",Collections.singletonList(reference())).getStatus());verifyNoInteractions(f.storage);f.imageMock.verify();
 }}
 @Test void unsafeAndInvalidReferenceInputsCannotReachTheImageEndpoint()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
  Fixture f=new Fixture(o);for(String category:Arrays.asList("sexual","political","terrorism")){o.ok(((com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(policy("edit"))).put("category",category).toString());assertEquals(ImageGenerationResult.Status.REJECTED,f.client.requestCommentImage("按要求处理","",Collections.singletonList(reference())).getStatus());}
  int before=o.calls.get();for(String ref:Arrays.asList("http://127.0.0.1/private.png","data:image/svg+xml;base64,YQ==","data:image/png;base64,YQ=="))assertEquals(ImageGenerationResult.Status.NEEDS_REFERENCE,f.client.requestCommentImage("修改图片","",Collections.singletonList(ref)).getStatus());assertEquals(before,o.calls.get());verifyNoInteractions(f.storage);f.imageMock.verify();
 }}
 @Test void semanticQuotaRefusalCannotBeBypassedByTheImageFallback()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){
  Fixture f=new Fixture(o);o.ok(policy("edit"));assertEquals(ImageGenerationResult.Status.RATE_LIMITED,f.client.requestCommentImage("重新生成","",Collections.singletonList(reference()),()->{throw new org.springframework.web.server.ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);}).getStatus());
  assertEquals(1,o.calls.get());verifyNoInteractions(f.storage);f.imageMock.verify();
 }}

 @Test void editRedirectCannotForwardReferenceBytesToAnUnconfiguredHost()throws Exception{
  java.util.concurrent.atomic.AtomicInteger leaked=new java.util.concurrent.atomic.AtomicInteger();com.sun.net.httpserver.HttpServer sink=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);sink.createContext("/",x->{leaked.incrementAndGet();x.sendResponseHeaders(200,-1);x.close();});sink.start();
  com.sun.net.httpserver.HttpServer source=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);String result=completion(policy("edit"));source.createContext("/v1/",x->{while(x.getRequestBody().read()!=-1){}if(x.getRequestURI().getPath().endsWith("/images/edits")){x.getResponseHeaders().set("Location","http://127.0.0.1:"+sink.getAddress().getPort()+"/steal");x.sendResponseHeaders(307,-1);}else{byte[] bytes=result.getBytes(java.nio.charset.StandardCharsets.UTF_8);x.getResponseHeaders().set("Content-Type","application/json");x.sendResponseHeaders(200,bytes.length);x.getResponseBody().write(bytes);}x.close();});source.start();
  try{PreferredAiProperties p=new PreferredAiProperties();p.setBaseUrl("http://127.0.0.1:"+source.getAddress().getPort()+"/v1");p.setApiKey("unit-private");ArticleImageService storage=mock(ArticleImageService.class);PreferredAiClient client=new PreferredAiClient(p,json,storage,new AiCommentProperties());assertEquals(ImageGenerationResult.Status.FAILED,client.requestCommentImage("修改图片","",Collections.singletonList(reference())).getStatus());assertEquals(0,leaked.get());verifyNoInteractions(storage);}finally{source.stop(0);sink.stop(0);}
 }

}
