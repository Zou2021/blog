package com.zou.blog.util;

import org.jsoup.Jsoup;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Estimates the reading time of a Markdown article by content type.
 */
public final class ReadingTimeEstimator {
    private static final int CHINESE_CHARACTERS_PER_MINUTE = 350;
    private static final int ENGLISH_WORDS_PER_MINUTE = 200;
    private static final int CODE_SECONDS_PER_LINE = 2;
    private static final int CODE_BLOCK_MIN_SECONDS = 10;
    private static final int CODE_BLOCK_MAX_SECONDS = 120;
    private static final int IMAGE_SECONDS = 8;
    private static final int MERMAID_SECONDS = 15;
    private static final int TABLE_SECONDS = 10;

    private static final Pattern FENCE_START_PATTERN = Pattern.compile("^[ \\t]*(`{3,}|~{3,})[ \\t]*(.*)$");
    private static final Pattern CHINESE_CHARACTER_PATTERN = Pattern.compile("[\\u3400-\\u4DBF\\u4E00-\\u9FFF\\uF900-\\uFAFF]");
    private static final Pattern ENGLISH_WORD_PATTERN = Pattern.compile("[A-Za-z0-9]+(?:['’-][A-Za-z0-9]+)*");
    private static final Pattern MARKDOWN_IMAGE_PATTERN = Pattern.compile("!\\[[^\\]]*]\\([^\\r\\n)]*\\)");
    private static final Pattern REFERENCE_IMAGE_PATTERN = Pattern.compile("!\\[[^\\]]*]\\s*\\[[^\\]]*]");
    private static final Pattern HTML_IMAGE_PATTERN = Pattern.compile("(?is)<img\\b[^>]*>");
    private static final Pattern HTML_TABLE_PATTERN = Pattern.compile("(?is)<table\\b");
    private static final Pattern MARKDOWN_TABLE_SEPARATOR_PATTERN = Pattern.compile(
            "(?m)^[ \\t]*\\|?[ \\t]*:?-{3,}:?[ \\t]*(?:\\|[ \\t]*:?-{3,}:?[ \\t]*)+\\|?[ \\t]*$"
    );
    private static final Pattern INLINE_LINK_PATTERN = Pattern.compile("(?<!!)\\[([^\\]]+)]\\([^\\r\\n)]*\\)");
    private static final Pattern REFERENCE_LINK_PATTERN = Pattern.compile("(?<!!)\\[([^\\]]+)]\\s*\\[[^\\]]*]");
    private static final Pattern LINK_DEFINITION_PATTERN = Pattern.compile("(?m)^[ \\t]*\\[[^\\]]+]:[ \\t]*\\S+.*$");
    private static final Pattern URL_PATTERN = Pattern.compile("(?i)\\b(?:https?|ftp)://\\S+");
    private static final Pattern HEADING_PATTERN = Pattern.compile("(?m)^[ \\t]{0,3}#{1,6}[ \\t]+");
    private static final Pattern BLOCKQUOTE_PATTERN = Pattern.compile("(?m)^[ \\t]{0,3}>[ \\t]?");
    private static final Pattern LIST_MARKER_PATTERN = Pattern.compile("(?m)^[ \\t]*(?:[-+*]|\\d+[.)])[ \\t]+");
    private static final Pattern MARKDOWN_DECORATION_PATTERN = Pattern.compile("[*_~`]");

    private ReadingTimeEstimator() {
    }

    public static int estimateMinutes(String markdown) {
        if (markdown == null || markdown.trim().isEmpty()) {
            return 1;
        }

        Extraction extraction = extractFencedBlocks(markdown);
        String prose = extraction.prose;

        int imageCount = countMatches(MARKDOWN_IMAGE_PATTERN, prose)
                + countMatches(REFERENCE_IMAGE_PATTERN, prose)
                + countMatches(HTML_IMAGE_PATTERN, prose);
        int tableCount = countMatches(MARKDOWN_TABLE_SEPARATOR_PATTERN, prose)
                + countMatches(HTML_TABLE_PATTERN, prose);

        prose = MARKDOWN_IMAGE_PATTERN.matcher(prose).replaceAll(" ");
        prose = REFERENCE_IMAGE_PATTERN.matcher(prose).replaceAll(" ");
        prose = HTML_IMAGE_PATTERN.matcher(prose).replaceAll(" ");
        prose = INLINE_LINK_PATTERN.matcher(prose).replaceAll("$1");
        prose = REFERENCE_LINK_PATTERN.matcher(prose).replaceAll("$1");
        prose = LINK_DEFINITION_PATTERN.matcher(prose).replaceAll(" ");
        prose = URL_PATTERN.matcher(prose).replaceAll(" ");
        prose = HEADING_PATTERN.matcher(prose).replaceAll("");
        prose = BLOCKQUOTE_PATTERN.matcher(prose).replaceAll("");
        prose = LIST_MARKER_PATTERN.matcher(prose).replaceAll("");
        prose = MARKDOWN_DECORATION_PATTERN.matcher(prose).replaceAll("");
        prose = Jsoup.parseBodyFragment(prose).text();

        int chineseCharacters = countMatches(CHINESE_CHARACTER_PATTERN, prose);
        int englishWords = countMatches(ENGLISH_WORD_PATTERN, prose);

        double seconds = chineseCharacters * 60.0 / CHINESE_CHARACTERS_PER_MINUTE
                + englishWords * 60.0 / ENGLISH_WORDS_PER_MINUTE
                + extraction.codeSeconds
                + extraction.mermaidCount * MERMAID_SECONDS
                + imageCount * IMAGE_SECONDS
                + tableCount * TABLE_SECONDS;

        return Math.max(1, (int) Math.ceil(seconds / 60.0));
    }

    private static Extraction extractFencedBlocks(String markdown) {
        String[] lines = markdown.split("\\r?\\n", -1);
        StringBuilder prose = new StringBuilder(markdown.length());
        StringBuilder block = new StringBuilder();
        String fence = null;
        String language = "";
        int codeSeconds = 0;
        int mermaidCount = 0;

        for (String line : lines) {
            if (fence == null) {
                Matcher matcher = FENCE_START_PATTERN.matcher(line);
                if (matcher.matches()) {
                    fence = matcher.group(1);
                    language = matcher.group(2).trim().toLowerCase(Locale.ROOT);
                    block.setLength(0);
                } else {
                    prose.append(line).append('\n');
                }
            } else if (isFenceClose(line, fence)) {
                if (isMermaid(language)) {
                    mermaidCount++;
                } else {
                    codeSeconds += estimateCodeSeconds(block.toString());
                }
                fence = null;
                language = "";
            } else {
                block.append(line).append('\n');
            }
        }

        if (fence != null) {
            if (isMermaid(language)) {
                mermaidCount++;
            } else {
                codeSeconds += estimateCodeSeconds(block.toString());
            }
        }

        return new Extraction(prose.toString(), codeSeconds, mermaidCount);
    }

    private static boolean isFenceClose(String line, String openingFence) {
        String trimmed = line.trim();
        if (trimmed.length() < openingFence.length() || trimmed.charAt(0) != openingFence.charAt(0)) {
            return false;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (trimmed.charAt(i) != openingFence.charAt(0)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isMermaid(String language) {
        return language.matches("(?:\\{?\\.?mermaid\\}?)(?:[ \\t].*)?");
    }

    private static int estimateCodeSeconds(String code) {
        int nonBlankLines = 0;
        for (String line : code.split("\\r?\\n")) {
            if (!line.trim().isEmpty()) {
                nonBlankLines++;
            }
        }
        if (nonBlankLines == 0) {
            return 0;
        }
        return Math.min(CODE_BLOCK_MAX_SECONDS,
                Math.max(CODE_BLOCK_MIN_SECONDS, nonBlankLines * CODE_SECONDS_PER_LINE));
    }

    private static int countMatches(Pattern pattern, String value) {
        int count = 0;
        Matcher matcher = pattern.matcher(value);
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    private static final class Extraction {
        private final String prose;
        private final int codeSeconds;
        private final int mermaidCount;

        private Extraction(String prose, int codeSeconds, int mermaidCount) {
            this.prose = prose;
            this.codeSeconds = codeSeconds;
            this.mermaidCount = mermaidCount;
        }
    }
}
