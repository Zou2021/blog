package com.total.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.*;

/** Validated server-owned Image API options, shared by every product image workflow. */
public final class ImageRequestOptions {
    public static final String PLANNING_INSTRUCTION="图片任务还应返回 image_options 对象，仅根据用户原话选择参数：output_format 可为 png/jpeg/webp/gif/svg，未指定默认png；size 可为合法宽x高或auto，横版、竖版按用户构图选择；background 为 auto/opaque/transparent；quality 默认max，画风中的低清、像素或模糊不等于降低渲染质量；只有用户明确要求快速草稿或降低输出质量时才用low/medium/high/xhigh/max；complexity 默认high，可按明确要求用low/medium/high；n为图片数量1到10；用户明确要求超出限制时保留原数字交由执行器说明限制，不要擅自缩减数量。GIF必须在prompt里写清主体、动作和循环要求，可设置frame_count为2到64、frame_duration_ms为20到2000毫秒。没有指定时不要编造帧数或尺寸，让执行器选默认值。透明背景用PNG、WebP或SVG。JPEG和WebP可指定output_compression为0到100。SVG和GIF只支持文字生成，不支持编辑输入图后输出SVG/GIF；修改GIF或SVG原文件时仍标为edit，由执行器明确告知不支持，不能伪装成静态PNG结果。多图需要超出服务尺寸预算时执行器会给出明确提示。用户仅要求代码、解释格式或讨论图片时不要触发生图。";
    public static final long MAX_PIXELS=8294400L;
    public final String format,size,background,quality,complexity;
    public final int count,frameCount,frameDurationMs;
    public final Integer compression;
    private boolean sizeExplicit;
    private ImageRequestOptions(String format,String size,String background,String quality,String complexity,int count,int frames,int duration,Integer compression){this.format=format;this.size=size;this.background=background;this.quality=quality;this.complexity=complexity;this.count=count;this.frameCount=frames;this.frameDurationMs=duration;this.compression=compression;}
    public static ImageRequestOptions from(JsonNode input){
        JsonNode n=input.has("image_options")?input.path("image_options"):input;
        if(!n.isObject())throw new ImageOperationException("图片参数需要是有效的选项。");
        String format=choice(n,"output_format","png","png","jpeg","webp","gif","svg");
        String background=choice(n,"background","auto","auto","opaque","transparent");
        String quality=choice(n,"quality","max","auto","low","medium","high","xhigh","max");
        String complexity=choice(n,"complexity","high","low","medium","high");
        int count=integer(n,"n",1,1,10),frames=integer(n,"frame_count",9,2,64),duration=integer(n,"frame_duration_ms",200,20,2000);
        if(!"gif".equals(format)&&(n.hasNonNull("frame_count")||n.hasNonNull("frame_duration_ms")))throw new ImageOperationException("帧数和帧时长只适用于 GIF 动图。");
        duration=(int)Math.round(duration/10d)*10;
        String fallback="gif".equals(format)?gifSize(frames,count):rasterSize(count);
        String size=n.path("size").asText(fallback).toLowerCase(Locale.ROOT);
        if("auto".equals(size)&&count>1)size=fallback;
        if(!"auto".equals(size)){
            if(!size.matches("[0-9]{1,4}x[0-9]{1,4}"))throw new ImageOperationException("图片尺寸请使用宽×高，例如 1536x1024。");
            String[] dimensions=size.split("x");int width=Integer.parseInt(dimensions[0]),height=Integer.parseInt(dimensions[1]);long pixels=(long)width*height;
            if(width<16||height<16||width%16!=0||height%16!=0||width>3840||height>3840||Math.max(width,height)>3*Math.min(width,height))throw new ImageOperationException("图片宽高须为16的倍数、每边不超过3840，长宽比不超过3:1。");
            if(pixels*count>MAX_PIXELS||(!"gif".equals(format)&&pixels<655360))throw new ImageOperationException("该图片尺寸超出支持范围，请调整分辨率。");
            if("gif".equals(format)&&pixels*frames*count>MAX_PIXELS)throw new ImageOperationException("动图总像素超过上限，请减少帧数、尺寸或数量。");
        }
        if("svg".equals(format)&&count!=1)throw new ImageOperationException("SVG 一次只能生成一张，请分次生成。");
        if("transparent".equals(background)&&!Arrays.asList("png","webp","svg").contains(format))throw new ImageOperationException("透明背景请使用 PNG、WebP 或 SVG。");
        Integer compression=n.hasNonNull("output_compression")?integer(n,"output_compression",100,0,100):null;
        if(compression!=null&&!Arrays.asList("jpeg","webp").contains(format))throw new ImageOperationException("只有 JPEG 和 WebP 支持压缩质量设置。");
        ImageRequestOptions result=new ImageRequestOptions(format,size,background,quality,complexity,count,frames,duration,compression);result.sizeExplicit=n.hasNonNull("size");return result;
    }
    public static ObjectNode mergeDefaults(com.fasterxml.jackson.databind.ObjectMapper json,JsonNode defaults,JsonNode changes){
        ObjectNode merged=json.createObjectNode();if(defaults!=null&&defaults.isObject())defaults.fields().forEachRemaining(e->merged.set(e.getKey(),e.getValue()));
        if(changes!=null&&changes.isObject()&&changes.hasNonNull("output_format")&&!changes.path("output_format").asText().equalsIgnoreCase(merged.path("output_format").asText("png"))){
            String format=changes.path("output_format").asText().toLowerCase(Locale.ROOT);if(!format.equals("gif"))merged.remove(Arrays.asList("frame_count","frame_duration_ms"));if(!Arrays.asList("jpeg","webp").contains(format))merged.remove("output_compression");if(!Arrays.asList("png","webp","svg").contains(format)&&merged.path("background").asText().equals("transparent"))merged.remove("background");if(format.equals("svg"))merged.remove("n");
            String oldSize=merged.path("size").asText();if(!format.equals("gif")&&oldSize.matches("[0-9]{1,4}x[0-9]{1,4}")){String[] d=oldSize.split("x");if((long)Integer.parseInt(d[0])*Integer.parseInt(d[1])<655360)merged.remove("size");}
        }
        if(changes!=null&&changes.isObject())changes.fields().forEachRemaining(e->merged.set(e.getKey(),e.getValue()));return merged;
    }
    public void validateEdit(){if("gif".equals(format))throw new ImageOperationException("目前官方改图接口不能输出 GIF 动图，可以按文字描述生成新的 GIF。");if("svg".equals(format))throw new ImageOperationException("目前官方编辑接口不支持输出 SVG。可以新生成 SVG，或选择 PNG、JPEG、WebP 改图。");}
    public void write(ObjectNode out){write(out,false);}
    public void write(ObjectNode out,boolean edit){out.put("output_format",format).put("size",edit&&!sizeExplicit?"auto":size).put("background",background).put("quality",quality).put("complexity",complexity).put("n",count);if("gif".equals(format))out.put("frame_count",frameCount).put("frame_duration_ms",frameDurationMs);if(compression!=null)out.put("output_compression",compression);}
    /** Existing quotas count delivered images; one GIF or SVG is one output. */
    public int costUnits(){return count;}
    public boolean needsOfficial(){return count!=1||!"png".equals(format)||!"1024x1024".equals(size)||!"auto".equals(background)||!"max".equals(quality)||!"high".equals(complexity)||compression!=null;}
    public void requireSingle(String surface){if(count!=1)throw new ImageOperationException(surface+"目前每次保存一张图片，请分次生成。");}
    private static String rasterSize(int count){int edge=Math.min(1024,(int)Math.sqrt(MAX_PIXELS/count));edge=Math.max(816,edge/16*16);return edge+"x"+edge;}
    private static String gifSize(int frames,int count){int edge=Math.min(512,(int)Math.sqrt(MAX_PIXELS/(frames*(long)count)));edge=Math.max(16,edge/16*16);return edge+"x"+edge;}
    private static int integer(JsonNode n,String key,int fallback,int low,int high){if(!n.hasNonNull(key))return fallback;JsonNode value=n.get(key);if(!value.isIntegralNumber()||!value.canConvertToInt()||value.intValue()<low||value.intValue()>high)throw new ImageOperationException(key.equals("n")?"一次可生成1到10张图片。":key.equals("frame_count")?"GIF 帧数须在2到64之间。":key.equals("frame_duration_ms")?"每帧时长须在20到2000毫秒之间。":"压缩质量须在0到100之间。");return value.intValue();}
    private static String choice(JsonNode n,String key,String fallback,String...allowed){if(!n.hasNonNull(key))return fallback;String value=n.path(key).asText("").toLowerCase(Locale.ROOT);if(!Arrays.asList(allowed).contains(value))throw new ImageOperationException("不支持所请求的图片选项，请调整格式、背景或质量设置。");return value;}
}
