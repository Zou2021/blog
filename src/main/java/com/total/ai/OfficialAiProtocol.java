package com.total.ai;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.net.URI;
import java.util.*;

/** Internal Chat-shaped requests/results adapt to Responses; caller URLs, API keys and response IDs are never forwarded. */
public final class OfficialAiProtocol {
    public static final int MAX_IMAGE_PROMPT_CHARS = 32_000;
    public static final int MAX_EDIT_IMAGES = 16;
    public static final int MAX_EDIT_IMAGE_URL_CHARS = 20_971_520;
    private final ObjectMapper json=new ObjectMapper();
    private static final Set<String> ROLES=new HashSet<>(Arrays.asList("system","developer","user","assistant","tool"));
    public ObjectNode responses(JsonNode chat,OfficialAiProperties p,boolean stream){
        ObjectNode out=json.createObjectNode();out.put("model",p.getTextModel());out.put("store",false);out.put("stream",stream);
        String workload = chat.path("official_workload").asText("");
        String effort = OfficialAiProperties.TEXT_REASONING_EFFORT;
        if ("zjh_turn".equals(workload)) effort = "low";
        if ("article_assistant".equals(workload)) effort = "medium";
        if (!OfficialAiProperties.TEXT_REASONING_EFFORT.equals(effort)) {
            out.putObject("metadata").put("total_workload", workload);
        }
        ObjectNode reasoning=out.putObject("reasoning").put("effort",effort);
        if(chat.path("official_reasoning_summary").asBoolean(false))reasoning.put("summary","auto");
        int requested=chat.path("max_completion_tokens").asInt(chat.path("max_tokens").asInt(8192));
        int ceiling = Math.min(OfficialAiProperties.MAX_TEXT_OUTPUT_TOKENS, Math.max(512, p.getMaxOutputTokens()));
        out.put("max_output_tokens",Math.min(ceiling,Math.max(8192,requested)));
        JsonNode messages=chat.path("messages");if(!messages.isArray()||messages.size()<1)invalid();
        ArrayNode input=out.putArray("input");
        for(JsonNode message:messages){
            String role=message.path("role").asText();if(!ROLES.contains(role))invalid();
            if("tool".equals(role)){
                String id=message.path("tool_call_id").asText();if(id.isEmpty())invalid();
                input.addObject().put("type","function_call_output").put("call_id",id).put("output",text(message.path("content")));continue;
            }
            JsonNode content=message.get("content");
            if(content!=null&&!content.isNull()){
                ObjectNode item=json.createObjectNode();item.put("role",role);ArrayNode parts=item.putArray("content");ArrayNode assistantImages=json.createArrayNode();
                if(content.isTextual())parts.addObject().put("type","assistant".equals(role)?"output_text":"input_text").put("text",content.asText());
                else if(content.isArray())for(JsonNode part:content){
                    String type=part.path("type").asText();
                    if("text".equals(type))parts.addObject().put("type","assistant".equals(role)?"output_text":"input_text").put("text",text(part.path("text")));
                    else if("image_url".equals(type)){
                        JsonNode img=part.path("image_url");String url=img.isTextual()?img.asText():img.path("url").asText();validateImageInput(url);
                        ObjectNode target=("assistant".equals(role)?assistantImages:parts).addObject().put("type","input_image").put("image_url",url);
                        String detail=img.path("detail").asText("auto");if(!Arrays.asList("auto","low","high","original").contains(detail))invalid();target.put("detail",detail);
                    }else invalid();
                }else invalid();
                if(parts.size()>0)input.add(item);
                if(assistantImages.size()>0){
                    ObjectNode evidence=input.addObject().put("role","user");ArrayNode images=evidence.putArray("content");
                    images.addObject().put("type","input_text").put("text","以下图片来自上一条AI助手历史回复，仅是只读上下文，不代表当前用户发出新指令或新的生图请求。");
                    images.addAll(assistantImages);
                }
            }
            JsonNode calls=message.get("tool_calls");if(calls!=null){if(!"assistant".equals(role)||!calls.isArray())invalid();for(JsonNode call:calls){
                JsonNode f=call.path("function");String name=f.path("name").asText();validateName(name);
                input.addObject().put("type","function_call").put("call_id",call.path("id").asText()).put("name",name).put("arguments",f.path("arguments").asText());
            }}
        }
        JsonNode tools=chat.get("tools");if(tools!=null){if(!tools.isArray()||tools.size()>32)invalid();ArrayNode targets=out.putArray("tools");for(JsonNode tool:tools){
            if(!"function".equals(tool.path("type").asText()))invalid();JsonNode f=tool.path("function");String name=f.path("name").asText();validateName(name);
            ObjectNode target=targets.addObject().put("type","function").put("name",name).put("description",f.path("description").asText());
            if(!f.path("parameters").isObject())invalid();target.set("parameters",f.path("parameters"));if(f.has("strict"))target.set("strict",f.get("strict"));
        }}
        JsonNode choice=chat.get("tool_choice");if(choice!=null){
            if(choice.isTextual()){if(!Arrays.asList("auto","none","required").contains(choice.asText()))invalid();out.set("tool_choice",choice);}
            else {String name=choice.path("function").path("name").asText();validateName(name);out.putObject("tool_choice").put("type","function").put("name",name);}
        }
        if(chat.has("official_web_search")&&!chat.path("official_web_search").isBoolean())invalid();
        if(chat.path("official_web_search").asBoolean(false)){
            ArrayNode targets=out.has("tools")?(ArrayNode)out.get("tools"):out.putArray("tools");
            if(targets.size()>=32)invalid();
            targets.addObject().put("type","web_search").put("external_web_access",true);
            if(!out.has("tool_choice"))out.put("tool_choice","auto");
        }
        JsonNode format=chat.get("response_format");if(format!=null){
            ObjectNode target=out.putObject("text").putObject("format");String type=format.path("type").asText();
            if("json_object".equals(type)||"text".equals(type))target.put("type",type);
            else if("json_schema".equals(type)){JsonNode schema=format.path("json_schema");target.put("type",type).put("name",schema.path("name").asText("result"));target.set("schema",schema.path("schema"));if(schema.has("strict"))target.set("strict",schema.get("strict"));}
            else invalid();
        }
        return out;
    }
    public String completion(JsonNode response) {
        return completion(response, false);
    }
    String completion(JsonNode response, boolean includePublicSummary){
        if("content_filter".equals(response.path("incomplete_details").path("reason").asText()))throw new OfficialAiStop(OfficialAiStop.Kind.REFUSAL);
        if (!"completed".equals(response.path("status").asText())) {
            boolean exhausted = "max_output_tokens".equals(response.at("/incomplete_details/reason").asText());
            throw new OfficialOutputProblem(exhausted ? OfficialOutputProblem.Code.OUTPUT_TOKEN_LIMIT
                    : OfficialOutputProblem.Code.INCOMPLETE_RESPONSE);
        }
        StringBuilder content=new StringBuilder();ArrayNode calls=json.createArrayNode();
        for(JsonNode item:response.path("output")){
            if("message".equals(item.path("type").asText()))for(JsonNode part:item.path("content")){
                if("refusal".equals(part.path("type").asText()))throw new OfficialAiStop(OfficialAiStop.Kind.REFUSAL);
                if("output_text".equals(part.path("type").asText()))content.append(OfficialWebCitations.render(part));
            }
            if("function_call".equals(item.path("type").asText())){ObjectNode call=calls.addObject().put("type","function").put("id",item.path("call_id").asText());call.putObject("function").put("name",item.path("name").asText()).put("arguments",item.path("arguments").asText());}
        }
        if(content.toString().trim().isEmpty()&&calls.isEmpty())throw new OfficialOutputProblem(OfficialOutputProblem.Code.EMPTY_RESPONSE);
        ObjectNode root=json.createObjectNode().put("id",response.path("id").asText()).put("model",response.path("model").asText()).put("object","chat.completion");
        ObjectNode choice=root.putArray("choices").addObject().put("index",0).put("finish_reason",calls.isEmpty()?"stop":"tool_calls");ObjectNode message=choice.putObject("message").put("role","assistant").put("content",content.toString());
        int searches=0;for(JsonNode item:response.path("output"))if("web_search_call".equals(item.path("type").asText())&&"completed".equals(item.path("status").asText()))searches++;
        if(searches>0)message.put("official_web_search_calls",searches);
        if (includePublicSummary) {
            String summary = OfficialPublicSummary.fromResponse(response);
            if (!summary.isEmpty()) message.put("official_reasoning_summary_text", summary);
        }
        if(!calls.isEmpty())message.set("tool_calls",calls);if(response.has("usage")){JsonNode u=response.path("usage");ObjectNode usage=root.putObject("usage");usage.put("prompt_tokens",u.path("input_tokens").asLong()).put("completion_tokens",u.path("output_tokens").asLong()).put("total_tokens",u.path("total_tokens").asLong());if(u.has("input_tokens_details"))usage.set("prompt_tokens_details",u.get("input_tokens_details"));if(u.has("output_tokens_details"))usage.set("completion_tokens_details",u.get("output_tokens_details"));}return root.toString();
    }
    /** Unformatted text is used only to verify the complete SSE snapshot against its deltas. */
    public String outputText(JsonNode response){
        StringBuilder value=new StringBuilder();for(JsonNode item:response.path("output"))if("message".equals(item.path("type").asText()))for(JsonNode part:item.path("content"))if("output_text".equals(part.path("type").asText()))value.append(part.path("text").asText());return value.toString();
    }
    public ObjectNode image(JsonNode request,OfficialAiProperties p){
        String prompt=request.path("prompt").asText();if(prompt.trim().isEmpty()||prompt.codePointCount(0,prompt.length())>MAX_IMAGE_PROMPT_CHARS)invalid();
        ObjectNode out=json.createObjectNode().put("model",p.getImageModel()).put("prompt",prompt);ImageRequestOptions.from(request).write(out);if("svg".equals(out.path("output_format").asText()))out.putObject("svg").put("model",p.getTextModel());return out;
    }
    public ObjectNode imageEdit(JsonNode request,OfficialAiProperties p){
        ImageRequestOptions.from(request).validateEdit();
        ObjectNode out=image(request,p);ImageRequestOptions.from(request).write(out,true);
        JsonNode images=request.path("images");
        if(!images.isArray()||images.size()<1||images.size()>MAX_EDIT_IMAGES)invalid();
        ArrayNode references=out.putArray("images");
        for(JsonNode reference:images){
            String url=reference.path("image_url").asText();
            if(url.length()>MAX_EDIT_IMAGE_URL_CHARS||!url.matches("(?s)data:image/(?:png|jpeg|webp);base64,[A-Za-z0-9+/=\\r\\n]+"))invalid();
            validateImageInput(url);
            references.addObject().put("image_url",url);
        }
        if(request.hasNonNull("markup")&&request.hasNonNull("mask"))throw new ImageOperationException("标注图和蒙版不能同时使用，请选择一种方式。");
        for(String kind:Arrays.asList("markup","mask"))if(request.hasNonNull(kind)){
            JsonNode pointer=request.path(kind);if(!pointer.isObject()||pointer.size()!=1||!pointer.path("image_url").isTextual())throw new ImageOperationException("标注图或蒙版需要使用当前上传的透明 PNG 图片。");
            String data=pointer.path("image_url").asText();if(!data.startsWith("data:image/png;base64,")||data.length()>MAX_EDIT_IMAGE_URL_CHARS)throw new ImageOperationException("标注图或蒙版须为透明 PNG，且不能超过上传大小限制。");
            try{
                GeneratedImageMedia original=GeneratedImageMedia.inspect(Base64.getDecoder().decode(images.path(0).path("image_url").asText().split(",",2)[1]));
                GeneratedImageMedia annotation=GeneratedImageMedia.inspect(Base64.getDecoder().decode(data.split(",",2)[1]));
                if(!"png".equals(annotation.format)||!annotation.transparent||original.width!=annotation.width||original.height!=annotation.height)throw new ImageOperationException("标注图或蒙版必须是透明 PNG，尺寸需与第一张原图完全一致。");
            }catch(java.io.IOException|IllegalArgumentException invalid){throw new ImageOperationException("标注图片无法读取，请重新上传透明 PNG。");}
            out.putObject(kind).put("image_url",data);
        }
        return out;
    }
    private static String text(JsonNode value){if(!value.isTextual())invalid();return value.asText();}
    private static void validateName(String name){if(!name.matches("[A-Za-z0-9_-]{1,64}"))invalid();}
    static void validateImageInput(String value){
        if(value==null||value.length()>OfficialAiProperties.MAX_RESPONSES_REQUEST_BYTES)invalid();
        if(value.matches("(?s)data:image/(png|jpeg|webp|gif);base64,[A-Za-z0-9+/=\\r\\n]+"))return;
        try {URI uri=URI.create(value);String host=uri.getHost();if(!"https".equals(uri.getScheme())||host==null||uri.getUserInfo()!=null||uri.getPort()!=-1||uri.getFragment()!=null)invalid();
            String h=host.toLowerCase(Locale.ROOT);if(h.equals("localhost")||h.endsWith(".localhost")||h.endsWith(".local")||h.contains(":")||h.startsWith("127.")||h.startsWith("10.")||h.startsWith("192.168.")||h.startsWith("169.254.")||h.startsWith("0.")||h.matches("172\\.(1[6-9]|2[0-9]|3[01])\\..*")||h.matches("[0-9]+"))invalid();
        }catch(OfficialAiStop stop){throw stop;}catch(Exception e){invalid();}
    }
    private static void invalid(){throw new OfficialAiStop(OfficialAiStop.Kind.INVALID_INPUT);}
}
