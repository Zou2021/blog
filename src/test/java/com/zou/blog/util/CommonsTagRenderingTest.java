package com.zou.blog.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommonsTagRenderingTest {

    @Test
    void tagNamesAreHtmlEscapedAndPathSegmentsUseRfcCompatibleEncoding() throws Exception {
        String html = Commons.show_tags(
                "C++,spring ai",
                "<img src=x onerror=alert(1)>,Spring & AI");

        assertTrue(html.contains("href=\"/tags/C%2B%2B\""));
        assertTrue(html.contains("href=\"/tags/spring%20ai\""));
        assertTrue(html.contains("&lt;img src=x onerror=alert(1)&gt;"));
        assertTrue(html.contains("Spring &amp; AI"));
        assertFalse(html.contains("<img"));
    }

    @Test
    void mismatchedAggregatesStillRenderOnlyCompletePairs() throws Exception {
        assertEquals("<a href=\"/tags/java\">Java</a>",
                Commons.show_tags("java,kotlin", "Java"));
    }
}
