package com.zou.blog.util;

import org.jsoup.Jsoup;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Produces a plain-text search window without sending the article body to the browser. */
public final class SearchSnippetExtractor {
    private static final int LEADING_CONTEXT = 40;
    private static final int TRAILING_CONTEXT = 60;

    private SearchSnippetExtractor() {
    }

    public static String extract(String content, String keyword) {
        if (TextUtils.isBlank(content) || TextUtils.isBlank(keyword)) {
            return "";
        }
        // Decode entities once, ignore script/style contents and preserve block boundaries.
        return extractPlain(Jsoup.parse(content).text(), keyword);
    }

    public static String extractPlain(String plainText, String keyword) {
        if (TextUtils.isBlank(plainText) || TextUtils.isBlank(keyword)) return "";
        Matcher match = Pattern.compile(Pattern.quote(keyword),
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(plainText);
        if (!match.find()) {
            return "";
        }
        int start = Math.max(0, match.start() - LEADING_CONTEXT);
        int end = Math.min(plainText.length(), match.end() + TRAILING_CONTEXT);
        // Keep UTF-16 surrogate pairs intact at both window boundaries.
        if (start > 0 && Character.isLowSurrogate(plainText.charAt(start))) {
            start--;
        }
        if (end < plainText.length() && Character.isHighSurrogate(plainText.charAt(end - 1))) {
            end++;
        }
        return (start > 0 ? "..." : "") + plainText.substring(start, end)
                + (end < plainText.length() ? "..." : "");
    }
}