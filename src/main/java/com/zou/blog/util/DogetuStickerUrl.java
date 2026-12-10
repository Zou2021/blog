package com.zou.blog.util;

import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Maps supported Dogetu image references to the current direct HTTPS asset. */
public final class DogetuStickerUrl {

    private static final String BASE = "https://www.dogetu.com/dogetu/images/emo_d/";
    private static final String ID = "([0-9a-f]{32})";
    private static final String EXT = "(jpe?g|png|gif|webp)";
    private static final Pattern IMAGE = Pattern.compile(
            "https://www\\.dogetu\\.com(?::443)?/(?:data/doutula|dogetu/images/emo_d)/"
                    + ID + "\\." + EXT, Pattern.CASE_INSENSITIVE);
    private static final Pattern TOKEN = Pattern.compile(
            "\\[:sticker:" + ID + ":" + EXT + ":\\]", Pattern.CASE_INSENSITIVE);

    private DogetuStickerUrl() {
    }

    /** Returns null for other hosts, schemes, ports, file names or additional URL components. */
    public static String canonical(String raw) {
        if (raw == null) return null;
        Matcher image = IMAGE.matcher(raw);
        return image.matches()
                ? BASE + image.group(1).toLowerCase(Locale.ROOT) + "." + image.group(2).toLowerCase(Locale.ROOT)
                : null;
    }

    public static String fromToken(String id, String ext) {
        return canonical(BASE + id + "." + ext);
    }

    /** Expands stored [:sticker:id:extension:] markers without interpreting other text. */
    public static String replaceTokens(String content, Function<String, String> renderUrl) {
        Matcher marker = TOKEN.matcher(content);
        if (!marker.find()) return content;
        StringBuffer output = new StringBuffer();
        do {
            String url = fromToken(marker.group(1), marker.group(2));
            marker.appendReplacement(output, Matcher.quoteReplacement(renderUrl.apply(url)));
        } while (marker.find());
        return marker.appendTail(output).toString();
    }
}
