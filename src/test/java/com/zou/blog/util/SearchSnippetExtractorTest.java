package com.zou.blog.util;

import org.junit.jupiter.api.Test;
import java.util.Locale;
import static org.junit.jupiter.api.Assertions.*;

class SearchSnippetExtractorTest {
    @Test
    void decodesAllHtmlEntitiesOnceAndKeepsEscapedCodeAsText() {
        assertEquals("© café <img> &lt;", SearchSnippetExtractor.extract(
                "<p>&copy; caf&eacute; &lt;img&gt; &#38;lt;</p>", "café"));
    }

    @Test
    void ignoresHiddenCodeAndKeepsBlockBoundaries() {
        assertEquals("", SearchSnippetExtractor.extract("<script>secret</script><p>body</p>", "secret"));
        assertEquals("one two", SearchSnippetExtractor.extract("<p>one</p><p>two</p>", "one two"));
    }

    @Test
    void matchingIsIndependentOfServerLocaleAndUsesOriginalOffsets() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("tr", "TR"));
            assertEquals("TITLE", SearchSnippetExtractor.extract("TITLE", "title"));
            assertEquals("İ title", SearchSnippetExtractor.extract("İ title", "title"));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void windowsStayBoundedAndPreserveUnicodeCharacters() {
        String content = String.join("", java.util.Collections.nCopies(70, "😀")) + "needle"
                + String.join("", java.util.Collections.nCopies(70, "😀"));
        String result = SearchSnippetExtractor.extract(content, "needle");
        assertTrue(result.startsWith("..."));
        assertTrue(result.endsWith("..."));
        assertTrue(result.contains("needle"));
        assertTrue(result.length() <= 114);
        for (int i = 0; i < result.length(); i++) {
            if (Character.isHighSurrogate(result.charAt(i))) {
                assertTrue(++i < result.length() && Character.isLowSurrogate(result.charAt(i)));
            } else {
                assertFalse(Character.isLowSurrogate(result.charAt(i)));
            }
        }
    }
}
