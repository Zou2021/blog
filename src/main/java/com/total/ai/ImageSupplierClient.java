package com.total.ai;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.total.ai.OfficialAiStop;

import okhttp3.*;


import javax.annotation.PreDestroy;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Third image tier. The miniapp's original supplier, with real reference bytes for edits. */
public class ImageSupplierClient {
    private final ImageSupplierProperties p;
    private final ObjectMapper json;
    private final OkHttpClient http;
    private final boolean loopbackTest;
    public ImageSupplierClient(ImageSupplierProperties p,ObjectMapper json){
        this(p,json,new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                .dns(host->{List<InetAddress> addresses=Dns.SYSTEM.lookup(host);for(InetAddress a:addresses)requirePublic(a);return addresses;})
                .connectTimeout(Math.max(100,p.getConnectTimeoutMs()),TimeUnit.MILLISECONDS)
                .readTimeout(600000,TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build(),false);
    }
    protected ImageSupplierClient(ImageSupplierProperties p,ObjectMapper json,OkHttpClient http,boolean loopbackTest){this.p=p;this.json=json;this.http=http;this.loopbackTest=loopbackTest;}
    public boolean isConfigured(){return p.isConfigured();}
    public String model(){return p.getModel();}
    public byte[] generate(ObjectNode source,List<String> references,int budget)throws Exception {
        if(!isConfigured())return null;
        URI origin=URI.create(p.getBaseUrl());
        boolean local=loopbackTest&&"http".equals(origin.getScheme())&&Arrays.asList("127.0.0.1","localhost").contains(origin.getHost());
        if(!local&&(!"https".equals(origin.getScheme())||!Arrays.asList("api.xmgyb001.top","zhi-api.com").contains(origin.getHost())||origin.getPort()!=-1))throw new IOException("Unapproved image origin");
        if(origin.getUserInfo()!=null||origin.getQuery()!=null||origin.getFragment()!=null||!Arrays.asList("/v1","/v1/").contains(origin.getPath()))throw new IOException("Invalid image origin");
        if(references.size()>4)throw new IOException("Too many image references");
        String prompt=source.path("prompt").asText();if(prompt.trim().isEmpty()||prompt.length()>12000)throw new IOException("Invalid image prompt");
        long allowance=AiGenerationScope.isActive()?AiGenerationScope.remainingMillis():Math.max(1,Math.min(budget,p.getTimeoutMs()));
        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(allowance);
        for(int pass=0;pass<2;pass++){
            ObjectNode body=json.createObjectNode().put("model",p.getModel()).put("prompt",prompt).put("n",1).put("size",source.path("size").asText(p.getSize()));
            if(pass==0){put(body,"quality",p.getQuality());put(body,"output_format",p.getOutputFormat());put(body,"response_format",p.getResponseFormat());}
            RequestBody wire;
            if(references.isEmpty())wire=RequestBody.create(body.toString(),MediaType.get("application/json"));
            else {
                MultipartBody.Builder form=new MultipartBody.Builder().setType(MultipartBody.FORM);
                Iterator<Map.Entry<String,JsonNode>> it=body.fields();while(it.hasNext()){Map.Entry<String,JsonNode> f=it.next();form.addFormDataPart(f.getKey(),f.getValue().asText());}
                long total=0;
                for(int i=0;i<references.size();i++){
                    String reference=references.get(i);
                    if(reference==null||reference.length()>12*1024*1024||!reference.matches("(?s)data:image/(png|jpeg|webp);base64,[A-Za-z0-9+/=\\r\\n]+"))throw new IOException("Invalid image reference");
                    String mime=reference.substring(5,reference.indexOf(';'));byte[] bytes=Base64.getMimeDecoder().decode(reference.substring(reference.indexOf(',')+1));
                    total+=bytes.length;if(total>12*1024*1024)throw new IOException("Image references too large");
                    form.addFormDataPart(references.size()==1?"image":"image[]","reference-"+i+(mime.equals("image/jpeg")?".jpg":mime.equals("image/png")?".png":".webp"),RequestBody.create(bytes,MediaType.get(mime)));
                }
                wire=form.build();
            }
            Request request=new Request.Builder().url(p.getBaseUrl().replaceAll("/+$","")+(references.isEmpty()?"/images/generations":"/images/edits"))
                    .header("Authorization","Bearer "+p.getApiKey().trim()).header("X-Title","Blog image fallback").post(wire).build();
            long remaining=remaining(deadline);
            OkHttpClient transport=AiGenerationScope.isActive()?http.newBuilder().readTimeout(remaining,TimeUnit.MILLISECONDS)
                    .writeTimeout(remaining,TimeUnit.MILLISECONDS).callTimeout(remaining,TimeUnit.MILLISECONDS).build():http;
            Call call=transport.newCall(request);call.timeout().timeout(remaining(deadline),TimeUnit.MILLISECONDS);
            try(Response response=call.execute()){
                byte[] raw=read(response.body(),response.isSuccessful()?24*1024*1024:64000);JsonNode root;
                try{root=json.readTree(raw);}catch(Exception invalid){throw new IOException("Invalid image provider response");}
                if(isRefusal(root))throw new OfficialAiStop(OfficialAiStop.Kind.REFUSAL);
                if(!response.isSuccessful()||root.hasNonNull("error")){
                    String error=root.path("error").path("message").asText().toLowerCase(Locale.ROOT);
                    if(pass==0&&response.code()==400&&(error.contains("quality")||error.contains("output_format")||error.contains("response_format")||error.contains("unknown parameter")))continue;
                    throw new IOException("Image provider unavailable "+response.code());
                }
                JsonNode image=root.path("data").path(0);String encoded=image.path("b64_json").asText();byte[] bytes;
                int max=Math.max(1,Math.min(15*1024*1024,p.getMaxBytes()));
                if(!encoded.isEmpty()){
                    if(encoded.length()>(long)max*4/3+8)throw new IOException("Image exceeds byte limit");
                    bytes=Base64.getMimeDecoder().decode(encoded);
                }else {
                    URI url=URI.create(image.path("url").asText());
                    if(!"https".equals(url.getScheme())||url.getHost()==null||url.getPort()!=-1||url.getUserInfo()!=null||url.getFragment()!=null)throw new IOException("Unsafe output image URL");
                    for(InetAddress address:http.dns().lookup(url.getHost()))requirePublic(address);
                    // The dedicated DNS resolver rejects private/reserved addresses on every lookup.
                    Call download=transport.newCall(new Request.Builder().url(url.toString()).get().build());download.timeout().timeout(remaining(deadline),TimeUnit.MILLISECONDS);
                    try(Response r=download.execute()){if(!r.isSuccessful())throw new IOException("Image download unavailable");bytes=read(r.body(),max);}finally{download.cancel();}
                }
                validate(bytes,max);remaining(deadline);return bytes;
            }finally{call.cancel();}
        }
        throw new IOException("Image provider options unavailable");
    }
    public static boolean isRefusal(JsonNode root){
        JsonNode e=root.path("error");String code=e.path("code").asText(),type=e.path("type").asText();
        return Arrays.asList("content_policy_violation","moderation_blocked","model_refusal","safety_violation","content_filter","policy_violation","refusal").contains(code)
                ||Arrays.asList("content_policy_error","moderation_error","safety_error").contains(type);
    }
    private static void put(ObjectNode n,String k,String v){if(v!=null&&!v.trim().isEmpty())n.put(k,v.trim());}
    private static long remaining(long deadline)throws IOException{long n=TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());if(n<1)throw new IOException("Image provider deadline exceeded");return AiGenerationScope.isActive()?Math.min(n,AiGenerationScope.remainingMillis()):n;}
    private static byte[] read(ResponseBody body,int max)throws IOException{
        if(body==null||body.contentLength()>max)throw new IOException("Image response exceeds limit");
        try(InputStream in=body.byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>max)throw new IOException("Image response exceeds limit");out.write(b,0,n);}return out.toByteArray();}
    }
    private static void validate(byte[] bytes,int max)throws IOException{
        if(bytes.length<1||bytes.length>max)throw new IOException("Invalid image length");ImageReader reader=null;
        try(ImageInputStream in=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){Iterator<ImageReader> it=ImageIO.getImageReaders(in);if(!it.hasNext())throw new IOException("Invalid image encoding");reader=it.next();reader.setInput(in,true,true);long pixels=(long)reader.getWidth(0)*reader.getHeight(0);if(pixels<1||pixels>16000000||reader.read(0)==null)throw new IOException("Invalid image dimensions");}finally{if(reader!=null)reader.dispose();}
    }
    public static void requirePublic(InetAddress a)throws UnknownHostException{
        byte[] b=a.getAddress();boolean reserved=b.length==4&&((b[0]&255)==0||(b[0]&255)>=224||((b[0]&255)==100&&(b[1]&255)>=64&&(b[1]&255)<=127)||((b[0]&255)==198&&((b[1]&255)==18||(b[1]&255)==19)))||b.length==16&&((b[0]&254)==252);
        if(a.isAnyLocalAddress()||a.isLoopbackAddress()||a.isSiteLocalAddress()||a.isLinkLocalAddress()||a.isMulticastAddress()||reserved)throw new UnknownHostException("Non-public image address denied");
    }
    @PreDestroy public void close(){http.connectionPool().evictAll();http.dispatcher().executorService().shutdown();}
}
