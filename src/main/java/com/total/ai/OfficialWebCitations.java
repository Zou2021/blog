package com.total.ai;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.util.*;

/** Render only official URL annotations; never turn model-written citation markers into invented URLs. */
public final class OfficialWebCitations {
    private OfficialWebCitations() { }

    static List<String> sourceUrls(JsonNode response) {
        Set<String> urls = new LinkedHashSet<>();
        for (JsonNode item : response.path("output")) {
            if (!"message".equals(item.path("type").asText())) continue;
            for (JsonNode part : item.path("content")) {
                if (!"output_text".equals(part.path("type").asText())) continue;
                for (JsonNode annotation : part.path("annotations")) {
                    if (!"url_citation".equals(annotation.path("type").asText())) continue;
                    String url = safeUrl(annotation.path("url").asText());
                    if (url != null) urls.add(url);
                }
            }
        }
        return new ArrayList<>(urls);
    }

    public static String render(JsonNode part) {
        String text=part.path("text").asText();
        if(!part.path("annotations").isArray()||part.path("annotations").isEmpty())return text;
        List<Citation> citations=new ArrayList<>();
        for(JsonNode annotation:part.path("annotations")) {
            if(!"url_citation".equals(annotation.path("type").asText()))continue;
            String url=safeUrl(annotation.path("url").asText());if(url==null)continue;
            int start=annotation.path("start_index").asInt(-1),end=annotation.path("end_index").asInt(-1);
            int count=text.codePointCount(0,text.length());
            citations.add(new Citation(start>=0&&end>=start&&end<=count?text.offsetByCodePoints(0,start):-1,
                    start>=0&&end>=start&&end<=count?text.offsetByCodePoints(0,end):-1,url));
        }
        if(citations.isEmpty())return stripMarkers(text);
        citations.sort(Comparator.comparingInt(c->c.start<0?Integer.MAX_VALUE:c.start));
        Map<String,Integer> numbers=new LinkedHashMap<>();StringBuilder rendered=new StringBuilder(),extra=new StringBuilder();int cursor=0,lastStart=-2,lastEnd=-2;
        for(Citation c:citations){
            if(!numbers.containsKey(c.url))numbers.put(c.url,numbers.size()+1);
            String link="[来源 "+numbers.get(c.url)+"](<"+c.url+">)";
            if(c.start==lastStart&&c.end==lastEnd){rendered.append(link);continue;}
            if(c.start<cursor){extra.append(' ').append(link);continue;}
            rendered.append(stripMarkers(text.substring(cursor,c.start)));
            String original=text.substring(c.start,c.end);
            rendered.append(stripMarkers(original));
            // Current Responses models may already emit a Markdown link at the annotated span.
            if(!original.contains(c.url))rendered.append(link);
            cursor=c.end;lastStart=c.start;lastEnd=c.end;
        }
        rendered.append(stripMarkers(text.substring(cursor)));
        if(extra.length()>0)rendered.append("\n\n来源：").append(extra);
        return rendered.toString();
    }
    public static String stripMarkers(String value){return value.replaceAll("\\uE200[^\\uE201]*\\uE201","");}
    private static String safeUrl(String value){
        try{
            if(value.length()>8192||value.chars().anyMatch(c->c<=32||c==127))return null;
            URI uri=new URI(value);if(!Arrays.asList("https","http").contains(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null)return null;
            return uri.toASCIIString().replace("<","%3C").replace(">","%3E").replace("(","%28").replace(")","%29");
        }catch(Exception invalid){return null;}
    }
    private static final class Citation{
        final int start,end;final String url;
        Citation(int start,int end,String url){this.start=start;this.end=end;this.url=url;}
    }
    /** Hide provider-only markers even when SSE splits them across deltas. Final annotated text replaces this preview. */
    public static final class Preview {
        private boolean marker;
        public String accept(String delta){
            StringBuilder out=new StringBuilder();for(int i=0;i<delta.length();i++){
                char c=delta.charAt(i);if(c=='\uE200'){marker=true;continue;}
                if(marker){if(c=='\uE201')marker=false;continue;}out.append(c);
            }return out.toString();
        }
    }
}
