package com.total.ai;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class GuidedImageEditTest {
 final ObjectMapper json=new ObjectMapper();
 String png(int w,int h,boolean alpha)throws Exception{BufferedImage image=new BufferedImage(w,h,alpha?BufferedImage.TYPE_INT_ARGB:BufferedImage.TYPE_INT_RGB);ByteArrayOutputStream out=new ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"png",out);return "data:image/png;base64,"+Base64.getEncoder().encodeToString(out.toByteArray());}
 ObjectNode request()throws Exception{ObjectNode body=json.createObjectNode().put("prompt","Change only the circled area");body.putArray("images").addObject().put("image_url",png(32,32,false));return body;}
 @Test void validTransparentAnnotationIsPassedWithOriginalImage()throws Exception{ObjectNode body=request();String layer=png(32,32,true);body.putObject("markup").put("image_url",layer);JsonNode wire=new OfficialAiProtocol().imageEdit(body,new OfficialAiProperties());assertEquals(layer,wire.at("/markup/image_url").asText());assertEquals(1,wire.path("images").size());}
 @Test void unsafeRemoteOpaqueWrongSizeOrCombinedLayersAreRejected()throws Exception{
  for(String layer:new String[]{"https://127.0.0.1/x.png",png(16,16,true),png(32,32,false)}){ObjectNode body=request();body.putObject("markup").put("image_url",layer);assertThrows(ImageOperationException.class,()->new OfficialAiProtocol().imageEdit(body,new OfficialAiProperties()));}
  ObjectNode combined=request();combined.putObject("markup").put("image_url",png(32,32,true));combined.putObject("mask").put("image_url",png(32,32,true));assertThrows(ImageOperationException.class,()->new OfficialAiProtocol().imageEdit(combined,new OfficialAiProperties()));
 }
}
