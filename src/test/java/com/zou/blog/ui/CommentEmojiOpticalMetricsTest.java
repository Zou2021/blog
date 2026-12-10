package com.zou.blog.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;
import static org.assertj.core.api.Assertions.assertThat;

class CommentEmojiOpticalMetricsTest {
    private byte[] read(String name) throws Exception {
        try(InputStream input=getClass().getClassLoader().getResourceAsStream(name);ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            assertThat(input).as(name).isNotNull();byte[] buffer=new byte[8192];int n;while((n=input.read(buffer))!=-1)out.write(buffer,0,n);return out.toByteArray();
        }
    }
    @Test void everyCatalogAssetHasFreshMetricsAndAStylesheetEntry() throws Exception {
        String catalog=new String(read("static/js/comment-emoji-catalog.js"),StandardCharsets.UTF_8);
        Matcher array=Pattern.compile("var names = \\[(.*?)\\];",Pattern.DOTALL).matcher(catalog);assertThat(array.find()).isTrue();
        Matcher quoted=Pattern.compile("'([^']+)'").matcher(array.group(1));Set<String> names=new HashSet<>();while(quoted.find())names.add(quoted.group(1));
        JsonNode metrics=new ObjectMapper().readTree(read("emoji-metrics.json"));Set<String> recorded=new HashSet<>();metrics.fieldNames().forEachRemaining(recorded::add);
        assertThat(recorded).isEqualTo(names);String css=new String(read("static/css/comment-emoji-optical.css"),StandardCharsets.UTF_8);
        for(String name:names) {
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(read("static/img/emoji/"+name+".png"));StringBuilder hex=new StringBuilder();for(byte b:digest)hex.append(String.format("%02x",b&255));
            assertThat(metrics.path(name).path("sha256").asText()).as(name+" changed: regenerate optical metrics").isEqualTo(hex.toString());
            assertThat(css).contains("/emoji/"+name+".png");
        }
    }
    @Test void visibleCentersAreCorrectedWithoutUnboundedEnlargement() throws Exception {
        JsonNode metrics=new ObjectMapper().readTree(read("emoji-metrics.json"));
        for(JsonNode m:metrics) {
            double w=m.path("width").asDouble(),h=m.path("height").asDouble(),scale=m.path("scale").asDouble();JsonNode b=m.path("bounds");
            assertThat(scale).isBetween(1d,1.25d);assertThat(b.path(0).asDouble()).isGreaterThanOrEqualTo(0);assertThat(b.path(2).asDouble()).isLessThanOrEqualTo(w);
            assertThat(b.path(1).asDouble()).isGreaterThanOrEqualTo(0);assertThat(b.path(3).asDouble()).isLessThanOrEqualTo(h);
            if(!m.path("animated").asBoolean()) {
                double cx=(b.path(0).asDouble()+b.path(2).asDouble())/2,cy=(b.path(1).asDouble()+b.path(3).asDouble())/2;
                assertThat(Math.abs((cx-w/2)/Math.max(w,h)*scale+m.path("x").asDouble()/100)).isLessThan(1e-7);
                assertThat(Math.abs((cy-h/2)/Math.max(w,h)*scale+m.path("y").asDouble()/100)).isLessThan(1e-7);
            }
        }
    }
}
