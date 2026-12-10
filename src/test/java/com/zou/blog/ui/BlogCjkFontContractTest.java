package com.zou.blog.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;

class BlogCjkFontContractTest {
    private byte[] read(String path) throws Exception {
        try (InputStream in=getClass().getClassLoader().getResourceAsStream(path);ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            assertThat(in).as(path).isNotNull();byte[] buffer=new byte[8192];int n;
            while((n=in.read(buffer))!=-1)out.write(buffer,0,n);return out.toByteArray();
        }
    }
    private String sha(byte[] bytes) throws Exception {
        StringBuilder out=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes))out.append(String.format("%02x",b&255));return out.toString();
    }
    @Test void packagedVariableSubsetsAreCompleteAndVersioned() throws Exception {
        JsonNode manifest=new ObjectMapper().readTree(read("static/fonts/cjk-manifest.json"));
        String css=new String(read("static/css/site-cjk-fonts.css"),StandardCharsets.UTF_8);
        assertThat(manifest.path("fonts").size()).isEqualTo(2);
        for(JsonNode family:manifest.path("fonts")) {
            assertThat(family.path("axes").path("wght").get(0).asDouble()).isLessThanOrEqualTo(400);
            assertThat(family.path("axes").path("wght").get(2).asDouble()).isGreaterThanOrEqualTo(700);
            Set<Integer> coverage=new HashSet<>();
            for(JsonNode file:family.path("files")) {
                String name=file.path("file").asText();byte[] bytes=read("static/fonts/"+name);String digest=sha(bytes);
                assertThat(new String(bytes,0,4,StandardCharsets.US_ASCII)).isEqualTo("wOF2");
                assertThat(digest).isEqualTo(file.path("sha256").asText());
                assertThat(css).contains(name+"?v="+digest.substring(0,10));
                for(JsonNode cp:file.path("codepoints"))assertThat(coverage.add(cp.asInt())).as("overlapping font ranges: "+name).isTrue();
            }
            "Spring Boot 增量发布：131 MB 的 JAR，实际只上传约 1 MB；CompletableFuture 超时后任务为什么还在跑".codePoints().forEach(cp->assertThat(coverage).contains(cp));
        }
        assertThat(css).doesNotContain("url(\"https://");
        String tokens=new String(read("static/css/site-design-tokens.css"),StandardCharsets.UTF_8);
        assertThat(tokens).contains("site-cjk-fonts.css?v="+sha(read("static/css/site-cjk-fonts.css")).substring(0,10));
    }
}
