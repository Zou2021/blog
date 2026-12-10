package com.zou.blog.service;

/** A requested image must not silently turn into an unrelated text-model answer. */
public final class ImageGenerationResult {
    public enum Status { NOT_REQUESTED, GENERATED, NEEDS_REFERENCE, RATE_LIMITED, REJECTED, UNSUPPORTED, FAILED }
    private final Status status;
    private final String url;
    private final String message;
    private String action;
    private java.util.List<String> urls;
    private ImageGenerationResult(Status status, String url, String message) {
        this.status = status; this.url = url; this.message = message;
    }
    public static ImageGenerationResult notRequested() { return new ImageGenerationResult(Status.NOT_REQUESTED, null, null); }
    public static ImageGenerationResult generated(String url) { return new ImageGenerationResult(Status.GENERATED, url, null); }
    public static ImageGenerationResult generated(String url,String action) { ImageGenerationResult result=generated(url);result.action=action;return result; }
    public static ImageGenerationResult generated(java.util.List<String> urls,String action){if(urls==null||urls.isEmpty())throw new IllegalArgumentException("Images required");ImageGenerationResult r=generated(urls.get(0),action);r.urls=java.util.Collections.unmodifiableList(new java.util.ArrayList<>(urls));return r;}
    ImageGenerationResult withCaption(String caption) {
        if (status != Status.GENERATED) return this;
        ImageGenerationResult result = new ImageGenerationResult(status, url, caption);
        result.action = action;
        result.urls = urls;
        return result;
    }
    public java.util.List<String> getUrls(){return urls!=null?urls:url==null?java.util.Collections.emptyList():java.util.Collections.singletonList(url);}
    public static ImageGenerationResult unsupported(String message){return new ImageGenerationResult(Status.UNSUPPORTED,null,message);}
    public static ImageGenerationResult needsReference(String message){return new ImageGenerationResult(Status.NEEDS_REFERENCE,null,message);}
    public static ImageGenerationResult rateLimited(){return new ImageGenerationResult(Status.RATE_LIMITED,null,"图片请求频率或今日体验额度已达上限，请稍后再试。");}
    public String getAction(){return action;}
    public static ImageGenerationResult rejected(String message) { return new ImageGenerationResult(Status.REJECTED, null, message); }
    public static ImageGenerationResult failed(String message) { return new ImageGenerationResult(Status.FAILED, null, message); }
    public Status getStatus() { return status; }
    public String getUrl() { return url; }
    public String getMessage() { return message; }
}
