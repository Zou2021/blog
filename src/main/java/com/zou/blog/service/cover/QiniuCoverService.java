package com.zou.blog.service.cover;

import com.zou.blog.config.QiniuCoverProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 后台缩略图选择器的数据源：七牛 {@code blog_cover/} 目录下的全部封面。
 *
 * <p>选中后存进文章的是原图 URL（和历史数据同一种写法），缩略图 URL 只用于选择器里预览——
 * 原图单张最大 3 MB，一次铺开 200 张会拖垮后台。</p>
 */
@Service
public class QiniuCoverService {

    /** 结尾的 ignore-error/1 与 QiniuImageUrl 保持一致：原图过大时退回原图，而不是返回 400 裂图。 */
    static final String PREVIEW_OPERATION = "imageMogr2/thumbnail/300x/quality/70/format/webp/ignore-error/1";
    private static final Pattern LEADING_NUMBER = Pattern.compile("^(\\d{1,9})");

    private final CoverObjectLister lister;
    private final QiniuCoverProperties properties;
    private final Clock clock;
    private volatile Snapshot snapshot;

    @Autowired
    public QiniuCoverService(CoverObjectLister lister, QiniuCoverProperties properties) {
        this(lister, properties, Clock.systemUTC());
    }

    QiniuCoverService(CoverObjectLister lister, QiniuCoverProperties properties, Clock clock) {
        this.lister = lister;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * @param refresh true 时跳过缓存，用于刚往七牛传了新封面的情况
     */
    public List<Cover> listCovers(boolean refresh) {
        Snapshot current = snapshot;
        Instant now = clock.instant();
        if (!refresh && current != null && now.isBefore(current.expiresAt)) {
            return current.covers;
        }
        QiniuCoverProperties.Cover config = properties.getCover();
        List<Cover> covers = toCovers(lister.list(config.getBucket(), config.getPrefix()), config);
        snapshot = new Snapshot(covers, now.plus(config.getCacheTtl()));
        return covers;
    }

    private List<Cover> toCovers(List<CoverObjectLister.StoredObject> objects,
                                 QiniuCoverProperties.Cover config) {
        String domain = trimTrailingSlash(config.getDomain());
        List<Cover> covers = new ArrayList<>();
        for (CoverObjectLister.StoredObject object : objects) {
            String key = object.getKey();
            // 七牛控制台建目录会留一个以 / 结尾的占位对象（mimeType 是 application/qiniu-object-manager）。
            if (key == null || key.isEmpty() || key.endsWith("/")) {
                continue;
            }
            if (object.getMimeType() == null
                    || !object.getMimeType().toLowerCase(Locale.ROOT).startsWith("image/")) {
                continue;
            }
            String url = domain + "/" + encodePath(key);
            String name = key.substring(key.lastIndexOf('/') + 1);
            covers.add(new Cover(key, name, url, url + "?" + PREVIEW_OPERATION));
        }
        covers.sort(NATURAL_ORDER);
        return Collections.unmodifiableList(covers);
    }

    /** 1.jpg, 2.jpg … 10.jpg … 200.jpg；纯字典序会把 10 排在 2 前面。 */
    static final Comparator<Cover> NATURAL_ORDER = (left, right) -> {
        Long a = leadingNumber(left.getName());
        Long b = leadingNumber(right.getName());
        if (a != null && b != null && !a.equals(b)) {
            return a.compareTo(b);
        }
        if (a != null && b == null) {
            return -1;
        }
        if (a == null && b != null) {
            return 1;
        }
        return left.getName().compareTo(right.getName());
    };

    private static Long leadingNumber(String name) {
        Matcher matcher = LEADING_NUMBER.matcher(name);
        return matcher.find() ? Long.valueOf(matcher.group(1)) : null;
    }

    private static String encodePath(String key) {
        StringBuilder result = new StringBuilder();
        for (String segment : key.split("/", -1)) {
            if (result.length() > 0) {
                result.append('/');
            }
            try {
                result.append(URLEncoder.encode(segment, "UTF-8").replace("+", "%20"));
            } catch (UnsupportedEncodingException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
        return result.toString();
    }

    private static String trimTrailingSlash(String value) {
        String trimmed = value == null ? "" : value.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    public static final class Cover {
        private final String key;
        private final String name;
        private final String url;
        private final String previewUrl;

        Cover(String key, String name, String url, String previewUrl) {
            this.key = key;
            this.name = name;
            this.url = url;
            this.previewUrl = previewUrl;
        }

        public String getKey() {
            return key;
        }

        public String getName() {
            return name;
        }

        /** 存进 article_thumbnail 的原图地址。 */
        public String getUrl() {
            return url;
        }

        public String getPreviewUrl() {
            return previewUrl;
        }
    }

    private static final class Snapshot {
        private final List<Cover> covers;
        private final Instant expiresAt;

        Snapshot(List<Cover> covers, Instant expiresAt) {
            this.covers = covers;
            this.expiresAt = expiresAt;
        }
    }
}
