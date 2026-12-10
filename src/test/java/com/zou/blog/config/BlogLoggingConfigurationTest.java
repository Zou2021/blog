package com.zou.blog.config;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class BlogLoggingConfigurationTest {

    @Test
    void rollingFilesAreBoundedAndInfoDoesNotDuplicateWarnings() throws Exception {
        String xml = readResource("logback-blog.xml");
        Document document = DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

        assertThat(document.getDocumentElement().getAttribute("scan")).isEqualTo("false");
        assertThat(xml).contains("<maxFileSize>100MB</maxFileSize>")
                .contains("<totalSizeCap>512MB</totalSizeCap>")
                .contains("<totalSizeCap>1GB</totalSizeCap>");

        String infoAppender = blockBetween(
                xml,
                "<appender name=\"INFO_FILE\"",
                "<appender name=\"WARN_FILE\"");
        assertThat(infoAppender)
                .contains("ch.qos.logback.classic.filter.LevelFilter")
                .contains("<level>INFO</level>")
                .contains("<onMatch>ACCEPT</onMatch>")
                .contains("<onMismatch>DENY</onMismatch>")
                .doesNotContain("<maxFileSize>4GB</maxFileSize>");
    }

    private static String blockBetween(String source, String startMarker, String endMarker) {
        int start = source.indexOf(startMarker);
        int end = source.indexOf(endMarker, start);
        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);
        return source.substring(start, end);
    }

    private static String readResource(String name) throws IOException {
        InputStream input = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream(name);
        if (input == null) {
            throw new IOException("Missing test resource: " + name);
        }
        try (InputStream stream = input;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
