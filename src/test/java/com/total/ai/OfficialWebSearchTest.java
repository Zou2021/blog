package com.total.ai;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import okhttp3.*;
import okhttp3.mockwebserver.*;
import org.junit.jupiter.api.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import static org.junit.jupiter.api.Assertions.*;

class OfficialWebSearchTest {
    final ObjectMapper json=new ObjectMapper();
    MockWebServer server;OfficialAiClient client;OfficialAiProperties settings;
    @BeforeEach void setup()throws Exception{
        server=new MockWebServer();server.start();settings=new OfficialAiProperties();settings.setBaseUrl(server.url("/v1").toString());
        settings.setApiKey("unit-search-test-key");settings.setCooldownMs(0);
        client=new OfficialAiClient(settings,new OkHttpClient(),new AtomicLong(1000)::get,true);
    }
    @AfterEach void cleanup()throws Exception{client.close();server.shutdown();}
    ObjectNode request(){ObjectNode r=json.createObjectNode().put("official_web_search",true);r.putArray("messages").addObject().put("role","user").put("content","搜索官方文档并引用来源");return r;}
    ObjectNode answer(String text,String url){
        ObjectNode r=json.createObjectNode().put("status","completed").put("model","gpt-6.2-astra");ArrayNode output=r.putArray("output");
        output.addObject().put("type","web_search_call").put("status","completed");
        ObjectNode part=output.addObject().put("type","message").putArray("content").addObject().put("type","output_text").put("text",text);
        int start=text.indexOf('\uE200');int end=text.indexOf('\uE201')+1;
        part.putArray("annotations").addObject().put("type","url_citation").put("start_index",text.codePointCount(0,start)).put("end_index",text.codePointCount(0,end)).put("url",url).put("title","Official documentation");
        return r;
    }
    @Test void searchIsOptInAndPreservesDocumentTools()throws Exception{
        ObjectNode request=request();ObjectNode f=request.putArray("tools").addObject().put("type","function").putObject("function").put("name","generate_document");f.putObject("parameters").put("type","object");
        ObjectNode wire=new OfficialAiProtocol().responses(request,settings,true);
        assertEquals("function",wire.at("/tools/0/type").asText());assertEquals("web_search",wire.at("/tools/1/type").asText());
        assertTrue(wire.at("/tools/1/external_web_access").asBoolean());assertEquals("auto",wire.path("tool_choice").asText());assertFalse(wire.has("official_web_search"));
        request.remove("official_web_search");wire=new OfficialAiProtocol().responses(request,settings,false);assertEquals(1,wire.path("tools").size());
        request.remove("tools");assertFalse(new OfficialAiProtocol().responses(request,settings,false).has("tools"));
    }
    @Test void onlyServerBooleanEnablesSearchAndArbitraryHostedToolsStayRejected(){
        ObjectNode r=request().put("official_web_search","true");assertThrows(OfficialAiStop.class,()->new OfficialAiProtocol().responses(r,settings,false));
        ObjectNode malicious=request();malicious.putArray("tools").addObject().put("type","mcp");assertThrows(OfficialAiStop.class,()->new OfficialAiProtocol().responses(malicious,settings,false));
    }
    @Test void nonStreamingCitationsBecomeSafeInlineMarkdownWithUnicodeOffsets()throws Exception{
        server.enqueue(new MockResponse().setBody(answer("😀官方支持搜索。\uE200cite\uE202turn0search0\uE201","https://developers.openai.com/api/docs/guides/tools-web-search").toString()));
        JsonNode r=json.readTree(client.text(request().toString(),3000,Function.identity()));String text=r.at("/choices/0/message/content").asText();
        assertTrue(text.startsWith("😀官方支持搜索。[来源 1](<https://developers.openai.com/"));assertFalse(text.contains("turn0search0"));assertEquals(1,r.at("/choices/0/message/official_web_search_calls").asInt());
        JsonNode sent=json.readTree(server.takeRequest().getBody().readUtf8());assertEquals("web_search",sent.at("/tools/0/type").asText());
    }
    @Test void streamChecksRawDeltasButReturnsFinalAnnotatedContentAndSummary()throws Exception{
        ObjectNode r=answer("支持。\uE200cite\uE202turn0search0\uE201","https://openai.com/search");
        String raw=r.at("/output/1/content/0/text").asText();
        String frames=event("response.reasoning_summary_text.delta",json.createObjectNode().put("delta","核对官方文档。"))
                +event("response.output_text.delta",json.createObjectNode().put("delta",raw.substring(0,6)))
                +event("response.output_text.delta",json.createObjectNode().put("delta",raw.substring(6)))
                +event("response.completed",json.createObjectNode().set("response",r));
        server.enqueue(new MockResponse().setHeader("Content-Type","text/event-stream").setBody(frames));
        List<String> deltas=new ArrayList<>(),summaries=new ArrayList<>();
        ObjectNode body=request().put("official_reasoning_summary",true);
        String result=client.stream(body.toString(),3000,deltas::add,summaries::add,Function.identity());
        assertEquals(raw,String.join("",deltas));assertEquals(Collections.singletonList("核对官方文档。"),summaries);
        assertTrue(json.readTree(result).at("/choices/0/message/content").asText().contains("[来源 1](<https://openai.com/search>)"));
    }
    @Test void malformedOffsetsStillKeepTheSourceAndUnsafeUrlsNeverBecomeLinks(){
        ObjectNode r=answer("正文\uE200cite\uE202id\uE201","https://example.com/a(b)");ObjectNode part=(ObjectNode)r.at("/output/1/content/0");
        ((ObjectNode)part.at("/annotations/0")).put("start_index",9999).put("end_index",10000);
        part.withArray("annotations").addObject().put("type","url_citation").put("url","javascript:alert(1)").put("start_index",0).put("end_index",1);
        String rendered=OfficialWebCitations.render(part);assertTrue(rendered.contains("正文"));assertTrue(rendered.contains("https://example.com/a%28b%29"));assertFalse(rendered.contains("javascript:"));assertFalse(rendered.contains("\uE200"));
    }
    @Test void citationPreviewNeverLeaksSplitProviderMarkers(){
        OfficialWebCitations.Preview preview=new OfficialWebCitations.Preview();
        assertEquals("正文",preview.accept("正文\uE200ci"));assertEquals("",preview.accept("te\uE202turn0"));assertEquals("继续",preview.accept("search0\uE201继续"));
    }
    @Test void anAlreadyClickableOfficialCitationIsNotDuplicated(){
        ObjectNode part=json.createObjectNode().put("text","支持。([官方文档](https://openai.com/search))");
        part.putArray("annotations").addObject().put("type","url_citation").put("url","https://openai.com/search").put("start_index",3).put("end_index",part.path("text").asText().length());
        assertEquals(part.path("text").asText(),OfficialWebCitations.render(part));
    }
    @Test void ordinaryTextWithoutSearchAnnotationsIsNotRewritten(){
        ObjectNode part=json.createObjectNode().put("text","用户要求保留的字符 \uE200cite\uE201");part.putArray("annotations");
        assertEquals(part.path("text").asText(),OfficialWebCitations.render(part));
    }
    private String event(String type,JsonNode fields){ObjectNode value=((ObjectNode)fields).deepCopy();value.put("type",type);return "data: "+value+"\n\n";}
}
