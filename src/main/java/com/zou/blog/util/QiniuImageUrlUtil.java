package com.zou.blog.util;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;

public final class QiniuImageUrlUtil {

    static final String HOME_THUMBNAIL_OPERATION =
            "imageMogr2/thumbnail/720x/quality/75/format/webp";
    /** 通栏大图（流萤主题首屏、文章头图）：1920 宽够铺满桌面，webp 压到 200~400 KB。 */
    static final String BANNER_OPERATION =
            "imageMogr2/thumbnail/1920x/quality/78/format/webp";
    /** 手机上的通栏大图：900 宽，约是 1920 版的四分之一大小。 */
    static final String BANNER_SMALL_OPERATION =
            "imageMogr2/thumbnail/900x/quality/75/format/webp";
    /**
     * 卡片封面的 srcset 档位：流萤桌面卡片最宽 428px，1 倍屏取 480、1.25 倍屏取 600；
     * 手机（整宽卡片）和高分屏仍取 720，与 {@link #HOME_THUMBNAIL_OPERATION} 同一地址，不会比原来大。
     */
    private static final int[] CARD_WIDTHS = {480, 600, 720};

    private QiniuImageUrlUtil() {
    }

    public static String homeThumbnail(String originalUrl) {
        return withOperation(originalUrl, HOME_THUMBNAIL_OPERATION);
    }

    public static String banner(String originalUrl) {
        return withOperation(originalUrl, BANNER_OPERATION);
    }

    public static String bannerSmall(String originalUrl) {
        return withOperation(originalUrl, BANNER_SMALL_OPERATION);
    }

    /** 卡片封面的 srcset；不是七牛地址（或地址里有空格、逗号，srcset 解析不了）时返回 null，模板就不输出这个属性。 */
    public static String cardSrcset(String originalUrl) {
        if (!isQiniu(originalUrl) || originalUrl.indexOf(',') >= 0 || originalUrl.trim().indexOf(' ') >= 0) {
            return null;
        }
        StringBuilder srcset = new StringBuilder();
        for (int width : CARD_WIDTHS) {
            if (srcset.length() > 0) {
                srcset.append(", ");
            }
            srcset.append(withOperation(originalUrl, "imageMogr2/thumbnail/" + width + "x/quality/75/format/webp"))
                    .append(' ').append(width).append('w');
        }
        return srcset.toString();
    }

    private static boolean isQiniu(String url) {
        if (url == null || url.trim().isEmpty()) {
            return false;
        }
        try {
            URI uri = new URI(url.trim());
            return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && BlogIdentity.isMediaHost(uri.getHost());
        } catch (URISyntaxException ignored) {
            return false;
        }
    }

    private static String withOperation(String originalUrl, String operation) {
        if (originalUrl == null || originalUrl.trim().isEmpty()) {
            return originalUrl;
        }

        String url = originalUrl.trim();
        if (!isQiniu(url)) {
            return originalUrl;
        }

        int fragmentIndex = url.indexOf('#');
        String fragment = fragmentIndex >= 0 ? url.substring(fragmentIndex) : "";
        String withoutFragment = fragmentIndex >= 0 ? url.substring(0, fragmentIndex) : url;
        int queryIndex = withoutFragment.indexOf('?');
        String base = queryIndex >= 0 ? withoutFragment.substring(0, queryIndex) : withoutFragment;
        String query = queryIndex >= 0 ? withoutFragment.substring(queryIndex + 1) : "";

        List<String> retainedParameters = new ArrayList<>();
        if (!query.isEmpty()) {
            for (String parameter : query.split("&")) {
                if (!parameter.isEmpty() && !parameter.startsWith("imageMogr2/")) {
                    retainedParameters.add(parameter);
                }
            }
        }
        retainedParameters.add(operation);
        return base + "?" + String.join("&", retainedParameters) + fragment;
    }
}
