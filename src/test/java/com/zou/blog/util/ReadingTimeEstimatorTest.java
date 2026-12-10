package com.zou.blog.util;

import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReadingTimeEstimatorTest {

    @Test
    void returnsAtLeastOneMinute() {
        assertEquals(1, ReadingTimeEstimator.estimateMinutes(null));
        assertEquals(1, ReadingTimeEstimator.estimateMinutes("   "));
        assertEquals(1, ReadingTimeEstimator.estimateMinutes("短文"));
    }

    @Test
    void roundsChineseAndEnglishProseUp() {
        assertEquals(1, ReadingTimeEstimator.estimateMinutes(repeat("中", 350)));
        assertEquals(2, ReadingTimeEstimator.estimateMinutes(repeat("中", 351)));

        String twoHundredWords = String.join(" ", Collections.nCopies(200, "word"));
        String twoHundredAndOneWords = twoHundredWords + " word";
        assertEquals(1, ReadingTimeEstimator.estimateMinutes(twoHundredWords));
        assertEquals(2, ReadingTimeEstimator.estimateMinutes(twoHundredAndOneWords));
    }

    @Test
    void treatsCodeMermaidImagesAndTablesAsReadingWork() {
        StringBuilder markdown = new StringBuilder("```java\n");
        for (int index = 0; index < 31; index++) {
            markdown.append("call();\n");
        }
        markdown.append("```\n");
        assertEquals(2, ReadingTimeEstimator.estimateMinutes(markdown.toString()));

        String mermaidDiagrams = String.join("\n", Collections.nCopies(5,
                "```mermaid\ngraph LR\nA --> B\n```"));
        assertEquals(2, ReadingTimeEstimator.estimateMinutes(mermaidDiagrams));

        String images = String.join("\n", Collections.nCopies(8, "![diagram](https://example.com/a.png)"));
        assertEquals(2, ReadingTimeEstimator.estimateMinutes(images));

        String tables = String.join("\n\n", Collections.nCopies(7, "| A | B |\n|---|---|\n| 1 | 2 |"));
        assertEquals(2, ReadingTimeEstimator.estimateMinutes(tables));
    }

    @Test
    void ignoresMarkdownUrlsAndFormattingNoise() {
        String longUrl = "https://example.com/" + repeat("path/", 300);
        String markdown = "# 标题\n\n[短链接](" + longUrl + ")\n\n**正文**";
        assertEquals(1, ReadingTimeEstimator.estimateMinutes(markdown));
    }

    private static String repeat(String value, int count) {
        return String.join("", Collections.nCopies(count, value));
    }
}
