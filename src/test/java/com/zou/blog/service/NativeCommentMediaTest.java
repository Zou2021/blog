package com.zou.blog.service;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.total.ai.*;
import org.junit.jupiter.api.Test;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.*;
import javax.imageio.metadata.*;
import javax.imageio.stream.ImageOutputStream;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class NativeCommentMediaTest {
 final ObjectMapper json=new ObjectMapper();final SemanticImageRoutingTest helpers=new SemanticImageRoutingTest();
 byte[] gif()throws Exception{ByteArrayOutputStream out=new ByteArrayOutputStream();ImageWriter writer=ImageIO.getImageWritersByFormatName("gif").next();try(ImageOutputStream stream=ImageIO.createImageOutputStream(out)){writer.setOutput(stream);writer.prepareWriteSequence(null);for(int i=0;i<3;i++){BufferedImage image=new BufferedImage(32,32,BufferedImage.TYPE_INT_RGB);image.setRGB(i,i,0xff0000);IIOMetadata meta=writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image),null);IIOMetadataNode root=(IIOMetadataNode)meta.getAsTree("javax_imageio_gif_image_1.0");IIOMetadataNode control=(IIOMetadataNode)root.getElementsByTagName("GraphicControlExtension").item(0);control.setAttribute("delayTime","10");meta.setFromTree("javax_imageio_gif_image_1.0",root);writer.writeToSequence(new IIOImage(image,null,meta),null);}writer.endWriteSequence();}finally{writer.dispose();}return out.toByteArray();}
 String policy(String action,String options)throws Exception{ObjectNode p=(ObjectNode)json.readTree(helpers.policy(action));p.set("image_options",json.readTree(options));return p.toString();}
 String response(byte[]...images)throws Exception{ObjectNode r=json.createObjectNode();ArrayNode data=r.putArray("data");for(byte[] image:images)data.addObject().put("b64_json",Base64.getEncoder().encodeToString(image));return r.toString();}
 SemanticImageRoutingTest.Fixture fixture(OfficialRoutingTest.OfficialStub o){SemanticImageRoutingTest.Fixture f=new SemanticImageRoutingTest.Fixture(o);when(f.storage.upload(any(byte[].class))).thenAnswer(c->"https://media.example.com/img/"+UUID.randomUUID()+"."+GeneratedImageMedia.inspect(c.getArgument(0)).extension);when(f.storage.uploadGenerated(any(GeneratedImageMedia.class))).thenAnswer(c->"https://media.example.com/img/"+UUID.randomUUID()+"."+((GeneratedImageMedia)c.getArgument(0)).extension);return f;}
 @Test void gifRemainsAnimatedAfterGenerationAndStorage()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){SemanticImageRoutingTest.Fixture f=fixture(o);byte[] bytes=gif();o.ok(policy("generate","{\"output_format\":\"gif\",\"size\":\"auto\",\"frame_count\":3,\"frame_duration_ms\":100}"));o.enqueue(200,response(bytes));ImageGenerationResult result=f.client.requestCommentImage("画一只眨眼猫咪动图","",Collections.emptyList());assertEquals(ImageGenerationResult.Status.GENERATED,result.getStatus());assertTrue(result.getUrl().endsWith(".gif"));verify(f.storage).upload(bytes);JsonNode wire=json.readTree(o.requests.get(1));assertEquals("gif",wire.path("output_format").asText());assertEquals(3,wire.path("frame_count").asInt());assertEquals(3,GeneratedImageMedia.inspect(bytes).frames);}}
 @Test void svgUsesSolAuthorAndVectorStorage()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){SemanticImageRoutingTest.Fixture f=fixture(o);byte[] svg="<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"1024\" height=\"1024\"><circle cx=\"512\" cy=\"512\" r=\"100\" fill=\"orange\"/></svg>".getBytes("UTF-8");o.ok(policy("generate","{\"output_format\":\"svg\"}"));o.enqueue(200,response(svg));ImageGenerationResult result=f.client.requestCommentImage("给我一个矢量图标","",Collections.emptyList());assertEquals(ImageGenerationResult.Status.GENERATED,result.getStatus());assertTrue(result.getUrl().endsWith(".svg"));assertEquals("gpt-6.2-astra",json.readTree(o.requests.get(1)).at("/svg/model").asText());verify(f.storage).uploadGenerated(argThat(m->m.format.equals("svg")&&Arrays.equals(svg,m.bytes)));}}
 @Test void multipleImagesAreNotSilentlyDiscarded()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){SemanticImageRoutingTest.Fixture f=fixture(o);o.ok(policy("generate","{\"n\":2}"));o.enqueue(200,response(SemanticImageRoutingTest.png(),SemanticImageRoutingTest.png()));ImageGenerationResult result=f.client.requestCommentImage("给我两张小猫照片","",Collections.emptyList());assertEquals(ImageGenerationResult.Status.GENERATED,result.getStatus());assertEquals(2,result.getUrls().size());assertNotEquals(result.getUrls().get(0),result.getUrls().get(1));verify(f.storage,times(2)).upload(any(byte[].class));}}
 @Test void gifEditingClearlyRepliesUnsupportedWithoutImageCallOrQuota()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){SemanticImageRoutingTest.Fixture f=fixture(o);o.ok(policy("edit","{}"));AtomicInteger units=new AtomicInteger();ImageGenerationResult result=f.client.requestCommentImage("把这个GIF里的猫变成蓝色","已有动图",Collections.singletonList("data:image/gif;base64,"+Base64.getEncoder().encodeToString(gif())),(java.util.function.IntConsumer)units::addAndGet);assertEquals(ImageGenerationResult.Status.UNSUPPORTED,result.getStatus());assertTrue(result.getMessage().contains("GIF"));assertEquals(1,o.calls.get());assertEquals(0,units.get());verifyNoInteractions(f.storage);}}
 @Test void transparentPixelsRemainTransparent()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){SemanticImageRoutingTest.Fixture f=fixture(o);BufferedImage image=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);image.setRGB(16,16,0xffff0000);ByteArrayOutputStream out=new ByteArrayOutputStream();ImageIO.write(image,"png",out);byte[] bytes=out.toByteArray();o.ok(policy("generate","{\"output_format\":\"png\",\"background\":\"transparent\"}"));o.enqueue(200,response(bytes));assertEquals(ImageGenerationResult.Status.GENERATED,f.client.requestCommentImage("生成透明背景贴纸","",Collections.emptyList()).getStatus());verify(f.storage).upload(bytes);assertTrue(GeneratedImageMedia.inspect(bytes).transparent);}}
 @Test void impossibleUserOptionsReceiveAnExplanationBeforeSpendingPixels()throws Exception{try(OfficialRoutingTest.OfficialStub o=new OfficialRoutingTest.OfficialStub()){SemanticImageRoutingTest.Fixture f=fixture(o);o.ok(policy("generate","{\"output_format\":\"gif\",\"frame_count\":1000}"));ImageGenerationResult result=f.client.requestCommentImage("生成1000帧动图","",Collections.emptyList());assertEquals(ImageGenerationResult.Status.UNSUPPORTED,result.getStatus());assertTrue(result.getMessage().contains("64"));assertEquals(1,o.calls.get());verifyNoInteractions(f.storage);}}
 @Test void threadTextRemakeUsesStoryInsteadOfReadingThePreviousImage() throws Exception {
  try (OfficialRoutingTest.OfficialStub o = new OfficialRoutingTest.OfficialStub()) {
   SemanticImageRoutingTest.Fixture f = fixture(o);
   ObjectNode plan = (ObjectNode) json.readTree(policy("generate",
       "{\"output_format\":\"gif\",\"frame_count\":3,\"frame_duration_ms\":100}"));
   plan.put("prompt", "老街豆腐坊，师傅给外婆和孩子盛豆腐，蒸汽轻轻飘动");
   o.ok(plan.toString());
   o.enqueue(200, response(gif()));
   ImageGenerationResult result = f.client.requestThreadImage("那就按故事内容重新生成GIF图片",
       "用户：外婆家巷子里有一家豆腐坊。", 1, () -> { throw new AssertionError("must not read original"); }, n -> {});
   assertEquals(ImageGenerationResult.Status.GENERATED, result.getStatus());
   assertEquals("generate", result.getAction());
   assertTrue(o.requests.get(0).contains("豆腐坊"));
   assertFalse(o.requests.get(0).contains("input_image"));
   JsonNode wire = json.readTree(o.requests.get(1));
   assertEquals("gif", wire.path("output_format").asText());
   assertFalse(wire.has("images"));
   assertTrue(wire.path("prompt").asText().contains("蒸汽"));
  }
 }

 @Test void textFirstDistinguishesDiscussionFromEditingAndDoesNotReadImagesEarly() throws Exception {
  try (OfficialRoutingTest.OfficialStub o = new OfficialRoutingTest.OfficialStub()) {
   SemanticImageRoutingTest.Fixture f = fixture(o);
   java.util.function.Supplier<java.util.List<String>> unused = () -> { throw new AssertionError("must not read original"); };
   o.ok(policy("none", "{}"));
   assertEquals(ImageGenerationResult.Status.NOT_REQUESTED, f.client.requestThreadImage(
       "这种动画怎么做出来的？", "前文有一张动图", 1, unused, n -> {}).getStatus());
   o.ok(policy("edit", "{\"output_format\":\"gif\"}"));
   assertEquals(ImageGenerationResult.Status.UNSUPPORTED, f.client.requestThreadImage(
       "保留原图构图，让这张静态图动起来", "旧图描述", 1, unused, n -> {}).getStatus());
   assertEquals(2, o.calls.get());
  }
 }

}
