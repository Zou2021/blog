package com.zou.blog.service.image;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 外链 URL 与七牛对象名之间的互转。
 *
 * <p>库里的链接有两种写法：中文文件名有的是百分号编码（%E5%BE%AE…），有的直接是中文；
 * 七牛的对象名是原始字符。比对前统一解码成对象名。</p>
 */
final class ImageUrlKeys {

    private ImageUrlKeys() {
    }

    /** 文本里所有指向 {@code domain/prefix...} 的对象名（解码后），按出现顺序去重。 */
    static Set<String> extract(String text, String domain, String prefix) {
        Set<String> keys = new LinkedHashSet<>();
        if (text == null || text.isEmpty()) {
            return keys;
        }
        String host = host(domain);
        Pattern pattern = Pattern.compile("(?i)(?:https?:)?//" + Pattern.quote(host) + "/("
                + Pattern.quote(prefix) + "[^\\s\"'()<>?#\\\\\\]\\[]+)");
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            keys.add(decode(matcher.group(1)));
        }
        return keys;
    }

    /** 对象名 → 可直接访问的外链：逐段百分号编码，斜杠保留。 */
    static String toUrl(String domain, String key) {
        StringBuilder url = new StringBuilder(trimTrailingSlash(domain));
        for (String segment : key.split("/", -1)) {
            url.append('/').append(encode(segment));
        }
        return url.toString();
    }

    static String host(String domain) {
        String value = trimTrailingSlash(domain.trim()).replaceFirst("(?i)^https?://", "");
        return value.toLowerCase(Locale.ROOT);
    }

    static String trimTrailingSlash(String domain) {
        String value = domain.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static String decode(String raw) {
        if (raw.indexOf('%') < 0) {
            return raw;
        }
        try {
            // URLDecoder 会把 + 当空格，而路径里的 + 就是 +
            return URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8");
        } catch (IllegalArgumentException | UnsupportedEncodingException e) {
            return raw;
        }
    }

    private static String encode(String segment) {
        try {
            return URLEncoder.encode(segment, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
