package com.total.ai;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ImageRequestOptionsTest {
 final ObjectMapper json=new ObjectMapper();
 ImageRequestOptions parse(String s)throws Exception{return ImageRequestOptions.from(json.readTree(s));}
 @Test void gifOptionsProduceAnimationAndRemainWithinPixelBudget()throws Exception{
  ImageRequestOptions o=parse("{\"output_format\":\"gif\",\"frame_count\":64,\"frame_duration_ms\":125,\"n\":2}");ObjectNode wire=json.createObjectNode();o.write(wire);String[] size=o.size.split("x");assertTrue((long)Integer.parseInt(size[0])*Integer.parseInt(size[1])*64*2<=ImageRequestOptions.MAX_PIXELS);assertEquals(130,o.frameDurationMs);assertEquals("gif",wire.path("output_format").asText());assertEquals(64,wire.path("frame_count").asInt());assertThrows(ImageOperationException.class,o::validateEdit);
 }
 @Test void explicitRasterOptionsSurviveTheProtocol()throws Exception{
  OfficialAiProtocol protocol=new OfficialAiProtocol();ObjectNode request=(ObjectNode)json.readTree("{\"prompt\":\"transparent logo\",\"output_format\":\"webp\",\"background\":\"transparent\",\"size\":\"1536x1024\",\"quality\":\"max\",\"output_compression\":90}");JsonNode wire=protocol.image(request,new OfficialAiProperties());assertEquals("webp",wire.path("output_format").asText());assertEquals("transparent",wire.path("background").asText());assertEquals("1536x1024",wire.path("size").asText());assertEquals(90,wire.path("output_compression").asInt());assertFalse(wire.has("frame_count"));
 }
 @Test void svgUsesThePinnedOfficialAuthoringModel()throws Exception{JsonNode wire=new OfficialAiProtocol().image(json.readTree("{\"prompt\":\"cat vector\",\"output_format\":\"svg\",\"svg\":{\"model\":\"untrusted-model\"}}"),new OfficialAiProperties());assertEquals("gpt-6.2-astra",wire.at("/svg/model").asText());}
 @Test void invalidOrUnsupportedCombinationsAreExplicit()throws Exception{
  for(String s:new String[]{"{\"output_format\":\"gif\",\"frame_count\":65}","{\"output_format\":\"gif\",\"size\":\"1024x1024\",\"frame_count\":9}","{\"size\":\"1023x1024\"}","{\"size\":\"3840x3840\"}","{\"output_format\":\"jpeg\",\"background\":\"transparent\"}","{\"output_format\":\"svg\",\"n\":2}","{\"frame_count\":9}"})assertThrows(ImageOperationException.class,()->parse(s),s);
  assertThrows(ImageOperationException.class,parse("{\"output_format\":\"svg\"}")::validateEdit);
 }
 @Test void localEditsRetainTheSourceCanvasUnlessTheUserChoosesAnotherSize()throws Exception{ImageRequestOptions unspecified=parse("{}");ObjectNode edit=json.createObjectNode();unspecified.write(edit,true);assertEquals("auto",edit.path("size").asText());ImageRequestOptions explicit=parse("{\"size\":\"1536x1024\"}");explicit.write(edit,true);assertEquals("1536x1024",edit.path("size").asText());}
 @Test void defaultsRetainMaximumQualityAndSingleImage()throws Exception{ImageRequestOptions o=parse("{}");assertEquals("max",o.quality);assertEquals("high",o.complexity);assertEquals("png",o.format);assertEquals("1024x1024",o.size);assertEquals(1,o.count);assertFalse(o.needsOfficial());}
}
