package com.total.ai;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;

/** Official API only. Failed attempts return null; terminal refusals/cancellation/partial streams never fall through. */
public final class OfficialAiClient implements AutoCloseable {
    private static final Logger log=LoggerFactory.getLogger(OfficialAiClient.class);
    private static final ConcurrentHashMap<String,AtomicLong> ACCOUNT_RETRY=new ConcurrentHashMap<>();
    private static final ExecutorService WORKERS=workers();
    private static ExecutorService workers(){
        ThreadPoolExecutor executor=new ThreadPoolExecutor(16,16,30,TimeUnit.SECONDS,
                new ArrayBlockingQueue<Runnable>(128),r->{Thread t=new Thread(r,"official-ai-generation");t.setDaemon(true);return t;},
                new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }
    private final OfficialAiProperties p;
    private final ObjectMapper json=new ObjectMapper();
    private final OfficialAiProtocol protocol=new OfficialAiProtocol();
    private final OkHttpClient http;
    private final LongSupplier clock;
    private final boolean testLoopback;
    private final ThreadLocal<AtomicReference<Call>> currentCall=new ThreadLocal<>();
    private final AtomicLong textRetry=new AtomicLong(),imageRetry=new AtomicLong();
    public OfficialAiClient(OfficialAiProperties p){this(p,buildHttp(p),
            ()->TimeUnit.NANOSECONDS.toMillis(System.nanoTime()),false);}
    private static OkHttpClient buildHttp(OfficialAiProperties p){
        OkHttpClient.Builder builder=new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                .connectTimeout(Math.max(100,p.getConnectTimeoutMs()),TimeUnit.MILLISECONDS)
                // Per-call deadlines below still enforce the shorter foreground budget.
                .readTimeout(Math.max(100,Math.max(p.getStreamTimeoutMs(),Math.max(p.getTextTimeoutMs(),p.getImageTimeoutMs()))),TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(false);
        if(p.getProxyToken()!=null&&!p.getProxyToken().isEmpty()){
            if(!Arrays.asList("127.0.0.1","localhost").contains(p.getProxyHost())||p.getProxyPort()<1||p.getProxyPort()>65535||p.getProxyToken().length()<32)throw new IllegalArgumentException("Invalid private official egress configuration");
            builder.proxy(new java.net.Proxy(java.net.Proxy.Type.HTTP,new java.net.InetSocketAddress(p.getProxyHost(),p.getProxyPort())))
                    .proxyAuthenticator((route,response)->response.request().header("Proxy-Authorization")!=null?null:response.request().newBuilder().header("Proxy-Authorization",Credentials.basic("official",p.getProxyToken())).build());
        }
        return builder.build();
    }
    OfficialAiClient(OfficialAiProperties p,OkHttpClient http,LongSupplier clock,boolean testLoopback){this.p=p;this.http=http;this.clock=clock;this.testLoopback=testLoopback;}
    public boolean isConfigured(){return p.isConfigured();}
    public boolean isFallbackEnabled() { return p.isFallbackEnabled(); }
    private <T> T unavailable(OfficialAiStop.Failure failure) {
        if (!isFallbackEnabled()) throw new OfficialAiStop(failure);
        return null;
    }
    public String textModel(){return p.getTextModel();}
    public String imageModel(){return p.getImageModel();}
    public int imageTimeoutMs(){return Math.max(1,p.getImageTimeoutMs());}
    public <T> T text(String chatBody,int budgetMs,Function<String,T> validate){
        return text(chatBody, budgetMs, (normalized, response) -> validate.apply(normalized));
    }

    /** Machine-readable answers need raw text and native citations separately. */
    public <T> Optional<T> textWithWebEvidence(String chatBody, int budgetMs,
            BiFunction<String, List<String>, T> validate) {
        Optional<T> output = text(chatBody, budgetMs, (normalized, response) -> {
            if (json.readTree(normalized).at("/choices/0/message/official_web_search_calls").asInt() < 1) {
                return Optional.empty();
            }
            return Optional.of(validate.apply(OfficialWebCitations.stripMarkers(protocol.outputText(response)),
                    OfficialWebCitations.sourceUrls(response)));
        });
        return output == null ? Optional.empty() : output;
    }

    private <T> T text(String chatBody, int budgetMs, SearchResponseValidator<T> validate) {
        if(!isConfigured())return unavailable(OfficialAiStop.Failure.OFFICIAL_UNAVAILABLE);
        JsonNode request=readInput(chatBody);ObjectNode wire=protocol.responses(request,p,false);
        return attempt(textRetry,false,budgetMs,p.getTextTimeoutMs(),emitted->{
            JsonNode result=send("/responses",wire,budgetMs,4*1024*1024);
            try {
                String normalized=protocol.completion(result, request.path("official_reasoning_summary").asBoolean(false));
                validateJsonContract(request,normalized);
                T validated=validate.apply(normalized, result);
                recordSearch(request,normalized,false);
                return validated;
            } catch (OfficialAiStop stop) {
                throw stop;
            } catch (Exception invalid) {
                String reason = invalid instanceof OfficialOutputProblem ? ((OfficialOutputProblem)invalid).code().name()
                        : invalid instanceof com.fasterxml.jackson.core.JsonProcessingException ? "INVALID_JSON"
                        : "RESULT_VALIDATION_FAILED";
                JsonNode usage = result.path("usage");
                log.warn("Official text validation failed: reason={}, outputLimit={}, outputTokens={}, reasoningTokens={}",
                        reason, wire.path("max_output_tokens").asInt(), usage.path("output_tokens").asInt(-1),
                        usage.at("/output_tokens_details/reasoning_tokens").asInt(-1));
                throw invalid;
            }
        });
    }

    @FunctionalInterface
    private interface SearchResponseValidator<T> {
        T apply(String normalized, JsonNode response) throws IOException;
    }
    public String stream(String chatBody,int budgetMs,Consumer<String> content,Function<String,String> validate){
        return stream(chatBody,budgetMs,content,null,validate);
    }
    public String stream(String chatBody,int budgetMs,Consumer<String> content,Consumer<String> summary,Function<String,String> validate){
        if(!isConfigured())return unavailable(OfficialAiStop.Failure.OFFICIAL_UNAVAILABLE);
        JsonNode request=readInput(chatBody);ObjectNode wire=protocol.responses(request,p,true);
        return attempt(textRetry,false,budgetMs,p.getStreamTimeoutMs(),emitted->{
            Call call=call("/responses",wire,budgetMs,p.getStreamTimeoutMs());try(Response response=call.execute()){
                check(response);if(response.body()==null)throw new IOException("empty body");
                BufferedReader reader=new BufferedReader(new InputStreamReader(new BoundedInput(response.body().byteStream(),4*1024*1024),StandardCharsets.UTF_8));
                OfficialPublicSummary publicSummary = new OfficialPublicSummary(summary != null && request.path("official_reasoning_summary").asBoolean(false)
                        ? part -> { emitted.set(true); summary.accept(part); } : null);
                StringBuilder frame=new StringBuilder(),delivered=new StringBuilder();String line;JsonNode completed=null;
                while((line=reader.readLine())!=null){
                    if(Thread.currentThread().isInterrupted())throw new OfficialAiStop(OfficialAiStop.Kind.CANCELLED);
                    if(line.isEmpty()){
                        if(frame.length()>0){JsonNode event=json.readTree(frame.toString());String type=event.path("type").asText();
                            if(type.contains("refusal"))throw new OfficialAiStop(OfficialAiStop.Kind.REFUSAL);
                            if("response.output_text.delta".equals(type)){String delta=event.path("delta").asText();if(!delta.isEmpty()){emitted.set(true);delivered.append(delta);content.accept(delta);}}
                            publicSummary.accept(event);
                            if("response.failed".equals(type)||"error".equals(type)||"response.incomplete".equals(type)){failure(event.has("response")?event.path("response"):event,response.code());}
                            if("response.completed".equals(type)){completed=event.path("response");break;}
                        }frame.setLength(0);
                    }else if(line.startsWith("data:")){String data=line.substring(5).trim();if("[DONE]".equals(data))break;if(frame.length()>0)frame.append('\n');frame.append(data);}
                }
                if(completed==null)throw new IOException("incomplete stream");String normalized=protocol.completion(completed);validateJsonContract(request,normalized);
                if(!delivered.toString().equals(protocol.outputText(completed)))throw new IOException("stream content mismatch");String result=validate.apply(normalized);recordSearch(request,normalized,true);return result;
            }finally{call.cancel();}
        });
    }
    public <T> T image(String imageBody,int budgetMs,Function<String,T> validate){
        if(!isConfigured())return unavailable(OfficialAiStop.Failure.OFFICIAL_UNAVAILABLE);ObjectNode wire=protocol.image(readInput(imageBody),p);
        return imageCall("/images/generations",wire,budgetMs,validate);
    }
    private void recordSearch(JsonNode request,String normalized,boolean stream)throws IOException{
        if(request.path("official_web_search").asBoolean(false))log.info("Official web search completed (calls={}, stream={})",
                json.readTree(normalized).at("/choices/0/message/official_web_search_calls").asInt(0),stream);
    }
    public <T> T editImage(String imageBody,int budgetMs,Function<String,T> validate){
        if(!isConfigured())return unavailable(OfficialAiStop.Failure.OFFICIAL_UNAVAILABLE);
        return imageCall("/images/edits",protocol.imageEdit(readInput(imageBody),p),budgetMs,validate);
    }
    public List<GeneratedImageMedia> generateMedia(String body,int budgetMs,boolean edit){
        JsonNode request=readInput(body);ImageRequestOptions options=ImageRequestOptions.from(request);if(edit)options.validateEdit();
        if(!isConfigured())return unavailable(OfficialAiStop.Failure.OFFICIAL_UNAVAILABLE);ObjectNode wire=edit?protocol.imageEdit(request,p):protocol.image(request,p);
        return attempt(imageRetry,true,budgetMs,p.getImageTimeoutMs(),emitted->{
            Call call=call(edit?"/images/edits":"/images/generations",wire,budgetMs);
            try(Response response=call.execute()){
                check(response,true);if(response.body()==null)throw new IOException("Missing media response");
                List<GeneratedImageMedia> media=new ArrayList<>();long total=0;
                try(com.fasterxml.jackson.core.JsonParser parser=json.getFactory().createParser(new BoundedInput(response.body().byteStream(),64*1024*1024))){
                    if(parser.nextToken()!=com.fasterxml.jackson.core.JsonToken.START_OBJECT)throw new IOException("Invalid media response");
                    while(parser.nextToken()!=com.fasterxml.jackson.core.JsonToken.END_OBJECT){
                        String field=parser.currentName();parser.nextToken();
                        if("error".equals(field)&&parser.currentToken()!=com.fasterxml.jackson.core.JsonToken.VALUE_NULL)failure(parser.readValueAsTree(),response.code(),true);
                        else if("data".equals(field)){
                            if(parser.currentToken()!=com.fasterxml.jackson.core.JsonToken.START_ARRAY)throw new IOException("Invalid media array");
                            while(parser.nextToken()!=com.fasterxml.jackson.core.JsonToken.END_ARRAY){
                                if(parser.currentToken()!=com.fasterxml.jackson.core.JsonToken.START_OBJECT||media.size()>=options.count)throw new IOException("Invalid media count");
                                byte[] bytes=null;
                                while(parser.nextToken()!=com.fasterxml.jackson.core.JsonToken.END_OBJECT){String name=parser.currentName();parser.nextToken();if("b64_json".equals(name)){
                                    if(bytes!=null||parser.currentToken()!=com.fasterxml.jackson.core.JsonToken.VALUE_STRING)throw new IOException("Invalid binary media");
                                    ByteArrayOutputStream out=new ByteArrayOutputStream(){@Override public synchronized void write(byte[] b,int o,int n){if(count+n>36*1024*1024)throw new IllegalArgumentException("Media exceeds limit");super.write(b,o,n);}@Override public synchronized void write(int b){if(count>=36*1024*1024)throw new IllegalArgumentException("Media exceeds limit");super.write(b);}};
                                    parser.readBinaryValue(out);bytes=out.toByteArray();
                                }else parser.skipChildren();}
                                GeneratedImageMedia image=GeneratedImageMedia.inspect(bytes);if(!options.format.equals(image.format)||"gif".equals(options.format)&&image.frames<2)throw new IOException("Unexpected media format");
                                if("gif".equals(options.format)&&(image.frames!=options.frameCount||image.durationMs!=options.frameCount*((options.frameDurationMs+5)/10*10)))throw new IOException("Unexpected animation timing");
                                if("transparent".equals(options.background)&&!"svg".equals(options.format)&&!image.transparent)throw new IOException("Expected transparent image");
                                total+=image.bytes.length;if(total>48*1024*1024)throw new IOException("Media batch exceeds limit");media.add(image);
                            }
                        }else parser.skipChildren();
                    }
                }
                if(media.size()!=options.count)throw new IOException("Unexpected image count");return media;
            }finally{call.cancel();}
        });
    }
    private <T> T imageCall(String endpoint,ObjectNode wire,int budgetMs,Function<String,T> validate){
        return attempt(imageRetry,true,budgetMs,p.getImageTimeoutMs(),emitted->{JsonNode result=send(endpoint,wire,budgetMs,64*1024*1024);
            if(!result.path("data").isArray()||result.path("data").size()!=wire.path("n").asInt(1)||!result.path("data").path(0).path("b64_json").isTextual())throw new IOException("invalid image response");
            return validate.apply(result.toString());});
    }
    private interface Work<T>{T run(AtomicBoolean emitted)throws Exception;}
    private <T> T attempt(AtomicLong retry,boolean image,int budget,int configured,Work<T> work){
        long now=clock.getAsLong();AtomicLong account=ACCOUNT_RETRY.computeIfAbsent(fingerprint(),k->new AtomicLong());
        if(account.get()>now)return unavailable(OfficialAiStop.Failure.OFFICIAL_QUOTA);
        if(retry.get()>now)return unavailable(OfficialAiStop.Failure.OFFICIAL_UNAVAILABLE);
        validateOrigin();int timeout=Math.max(1,Math.min(Math.max(1,budget),Math.max(1,configured)));AtomicBoolean emitted=new AtomicBoolean();
        Future<T> future=null;AtomicReference<Call> active=new AtomicReference<>();
        boolean waitForCompletion=AiGenerationScope.isActive();
        final long generationDeadline=waitForCompletion?AiGenerationScope.deadlineEpochMillis():0L;
        if(waitForCompletion)AiGenerationScope.remainingMillis();
        try{future=WORKERS.submit(()->{
            currentCall.set(active);
            try(AiGenerationScope scope=waitForCompletion?AiGenerationScope.openUntil(generationDeadline):null){return work.run(emitted);}
            finally{currentCall.remove();}
        });T result=future.get(waitForCompletion?AiGenerationScope.remainingMillis():timeout,TimeUnit.MILLISECONDS);if(result==null)throw new IOException("empty validated result");retry.set(0);return result;}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new OfficialAiStop(OfficialAiStop.Kind.CANCELLED);}
        catch(Exception e){Throwable cause=e instanceof ExecutionException?e.getCause():e;
            if(cause instanceof OfficialAiStop)throw (OfficialAiStop)cause;
            if(cause instanceof ImageOperationException)throw (ImageOperationException)cause;
            if(cause instanceof AiGenerationScope.DeadlineExceededException)throw (AiGenerationScope.DeadlineExceededException)cause;
            if(waitForCompletion){
                if(cause instanceof TimeoutException)throw new AiGenerationScope.DeadlineExceededException();
                AiGenerationScope.remainingMillis();
            }
            String reason=cause instanceof UpstreamFailure?((UpstreamFailure)cause).reason:
                    cause instanceof TimeoutException||cause instanceof java.net.SocketTimeoutException?"transport_timeout":
                    cause instanceof IOException?"transport_error":"invalid_result";
            if(cause instanceof UpstreamFailure&&((UpstreamFailure)cause).quota)account.set(now+Math.max(1000,p.getQuotaCooldownMs()));
            else if (isFallbackEnabled() || !"invalid_result".equals(reason)) retry.set(now+Math.max(0,p.getCooldownMs()));
            log.warn("Official AI {} unavailable ({}), fallbackEnabled={}",image?"image":"text",reason,isFallbackEnabled());
            if(emitted.get())throw new OfficialAiStop(OfficialAiStop.Kind.PARTIAL_STREAM);
            OfficialAiStop.Failure failure = OfficialAiStop.Failure.OFFICIAL_UNAVAILABLE;
            if ("insufficient_quota".equals(reason)) failure = OfficialAiStop.Failure.OFFICIAL_QUOTA;
            else if ("transport_timeout".equals(reason)) failure = OfficialAiStop.Failure.OFFICIAL_TIMEOUT;
            else if (cause instanceof OfficialOutputProblem && ((OfficialOutputProblem)cause).code()==OfficialOutputProblem.Code.OUTPUT_TOKEN_LIMIT)
                failure = OfficialAiStop.Failure.OFFICIAL_OUTPUT_LIMIT;
            else if ("invalid_result".equals(reason)) failure = OfficialAiStop.Failure.OFFICIAL_BAD_RESULT;
            return unavailable(failure);
        }finally{if(future!=null&&!future.isDone()){Call call=active.get();if(call!=null)call.cancel();future.cancel(true);}}
    }
    private JsonNode readInput(String value){
        if(value==null||value.getBytes(StandardCharsets.UTF_8).length>Math.max(1024,p.getMaxRequestBytes()))throw new OfficialAiStop(OfficialAiStop.Kind.INVALID_INPUT);
        try{JsonNode node=json.readTree(value);if(node==null||!node.isObject())throw new IOException("object required");return node;}
        catch(Exception e){throw new OfficialAiStop(OfficialAiStop.Kind.INVALID_INPUT);}
    }
    private void validateOrigin(){
        try{URI uri=URI.create(p.getBaseUrl());boolean local=testLoopback&&"http".equals(uri.getScheme())&&Arrays.asList("localhost","127.0.0.1").contains(uri.getHost());
            if(!local&&(!"https".equals(uri.getScheme())||!"api.openai.com".equalsIgnoreCase(uri.getHost())||uri.getPort()!=-1))throw new IllegalArgumentException();
            if(uri.getUserInfo()!=null||uri.getRawQuery()!=null||uri.getRawFragment()!=null||!Arrays.asList("/v1","/v1/").contains(uri.getPath()))throw new IllegalArgumentException();
            if(!OfficialAiProperties.TEXT_MODEL.equals(p.getTextModel())||!"gpt-image-2.6-sunburst".equals(p.getImageModel()))throw new IllegalArgumentException();
        }catch(Exception e){throw new OfficialAiStop(OfficialAiStop.Kind.INVALID_INPUT);}
    }
    private Call call(String path,ObjectNode value,int budget){
        return call(path,value,budget,path.startsWith("/images")?p.getImageTimeoutMs():p.getTextTimeoutMs());
    }
    private Call call(String path,ObjectNode value,int budget,int configured){
        if(Thread.currentThread().isInterrupted())throw new OfficialAiStop(OfficialAiStop.Kind.CANCELLED);
        validateOrigin();byte[] body=value.toString().getBytes(StandardCharsets.UTF_8);if(body.length>p.getMaxRequestBytes())throw new OfficialAiStop(OfficialAiStop.Kind.INVALID_INPUT);
        Request request=new Request.Builder().url(p.getBaseUrl().replaceAll("/+$","")+path).header("Authorization","Bearer "+p.getApiKey().trim())
                .header("Content-Type","application/json").post(RequestBody.create(body,MediaType.parse("application/json; charset=utf-8"))).build();
        long remaining=AiGenerationScope.isActive()?AiGenerationScope.remainingMillis():Math.max(1,Math.min(budget,configured));
        OkHttpClient transport=AiGenerationScope.isActive()?http.newBuilder().readTimeout(remaining,TimeUnit.MILLISECONDS)
                .writeTimeout(remaining,TimeUnit.MILLISECONDS).callTimeout(remaining,TimeUnit.MILLISECONDS).build():http;
        Call call=transport.newCall(request);AtomicReference<Call> active=currentCall.get();if(active!=null)active.set(call);
        call.timeout().timeout(remaining,TimeUnit.MILLISECONDS);
        return call;
    }
    private JsonNode send(String path,ObjectNode value,int budget,int limit)throws Exception{
        boolean image=path.startsWith("/images/");
        Call call=call(path,value,budget);try(Response response=call.execute()){check(response,image);if(response.body()==null)throw new IOException("empty body");
            byte[] bytes=readBounded(response.body().byteStream(),limit);JsonNode parsed=json.readTree(bytes);if(parsed==null||parsed.hasNonNull("error"))failure(parsed,response.code(),image);return parsed;
        }finally{call.cancel();}
    }
    private void check(Response response)throws Exception{check(response,false);}
    private void check(Response response,boolean image)throws Exception{
        if(response.isSuccessful())return;JsonNode body=null;
        if(response.body()!=null)try{body=json.readTree(readBounded(response.body().byteStream(),64000));}catch(Exception ignored){}
        failure(body,response.code(),image);
    }
    private void failure(JsonNode body,int status){failure(body,status,false);}
    private void failure(JsonNode body,int status,boolean image){
        JsonNode e=body==null?json.createObjectNode():body.has("error")?body.path("error"):body;String code=e.path("code").asText(),type=e.path("type").asText();
        if(Arrays.asList("content_policy_violation","moderation_blocked","model_refusal","safety_violation","content_filter","policy_violation","refusal").contains(code)||Arrays.asList("content_policy_error","moderation_error","safety_error").contains(type)||"content_filter".equals(body==null?"":body.path("incomplete_details").path("reason").asText()))throw new OfficialAiStop(OfficialAiStop.Kind.REFUSAL);
        boolean quota="insufficient_quota".equals(type)||Arrays.asList("insufficient_quota","billing_hard_limit_reached","billing_not_active","billing_limit_reached","project_spend_limit_exceeded","organization_usage_limit_exceeded","usage_limit_reached").contains(code)||status==402;
        if(image&&!quota&&(status==400||status==422)&&"image_generation_user_error".equals(type)){
            String parameter=e.path("param").asText();
            if("size".equals(parameter))throw new ImageOperationException("官方接口不支持这组图片尺寸和帧数。请使用自动尺寸；如需 GIF，可尝试 512×512 并减少帧数或张数。");
            if(Arrays.asList("images","image","mask","markup").contains(parameter))throw new ImageOperationException("官方接口无法处理这组参考图片、标注或蒙版，请检查原图格式和尺寸后重试。");
            throw new ImageOperationException("官方接口不支持这组图片参数，请调整格式、帧数或输出设置后重试。");
        }
        throw new UpstreamFailure(quota,quota?"insufficient_quota":status==429?"rate_limit":status==401||status==403?"authentication_or_access":"upstream_"+status);
    }
    private void validateJsonContract(JsonNode request,String response)throws Exception{
        if(!request.has("response_format"))return;String kind=request.path("response_format").path("type").asText();if(!"json_object".equals(kind)&&!"json_schema".equals(kind))return;
        String content=json.readTree(response).path("choices").path(0).path("message").path("content").asText();JsonNode value;
        try { value=json.readTree(content); }
        catch (com.fasterxml.jackson.core.JsonProcessingException malformed) { throw new OfficialOutputProblem(OfficialOutputProblem.Code.INVALID_JSON); }
        if(value==null||!value.isObject())throw new OfficialOutputProblem(OfficialOutputProblem.Code.INVALID_JSON);
    }
    private String fingerprint(){try{byte[] value=MessageDigest.getInstance("SHA-256").digest((p.getBaseUrl()+"\n"+p.getApiKey()).getBytes(StandardCharsets.UTF_8));return Base64.getEncoder().encodeToString(value);}catch(Exception e){throw new IllegalStateException("SHA unavailable");}}
    private static byte[] readBounded(InputStream in,int limit)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(out.size()+n>limit)throw new IOException("upstream body limit");out.write(buffer,0,n);}return out.toByteArray();}
    private static final class UpstreamFailure extends RuntimeException{final boolean quota;final String reason;UpstreamFailure(boolean quota,String reason){super(reason);this.quota=quota;this.reason=reason;}}
    private static final class BoundedInput extends FilterInputStream{private final int limit;private int count;BoundedInput(InputStream in,int limit){super(in);this.limit=limit;}@Override public int read()throws IOException{int n=super.read();if(n>=0&&++count>limit)throw new IOException("body limit");return n;}@Override public int read(byte[] b,int o,int l)throws IOException{int n=super.read(b,o,l);if(n>0&&(count+=n)>limit)throw new IOException("body limit");return n;}}
    @Override public void close(){http.dispatcher().executorService().shutdown();http.connectionPool().evictAll();}
}
