package com.zou.blog.email;

import com.zou.blog.util.BlogIdentity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把邮件正文里的图床图片改成 cid 内嵌附件。
 *
 * <p>media.example.com 开了 Referer 白名单且不放行空 Referer，QQ 邮箱打开邮件时
 * 带的是 mail.qq.com 或干脆不带，图片一律 403 显示成裂图。发信前由服务器按站点
 * Referer 取一份 720 宽的 JPEG 塞进邮件，收件端不再访问图床，也就不受防盗链影响。</p>
 *
 * <p>任何一张取不到（超时、原图超过七牛处理上限 20 MB 等）都保留原链接，
 * 不影响邮件发出。</p>
 */
@Slf4j
@Component
public class EmailInlineImageEmbedder {

    static final int MAX_IMAGES = 6;
    static final int MAX_IMAGE_BYTES = 3 * 1024 * 1024;
    static final int MAX_TOTAL_BYTES = 8 * 1024 * 1024;
    private static final int TIMEOUT_MILLIS = 10000;
    /** 只缩不放；统一转 JPEG，老邮件客户端不认 webp。 */
    private static final String EMAIL_VARIANT = "?imageMogr2/thumbnail/720x%3E/format/jpg/quality/80";

    private static final Pattern IMG_SRC = Pattern.compile(
            "(?i)(<img\\b[^>]*?\\bsrc\\s*=\\s*\")"
                    + "(https://[^\"\\s<>]+)(\")");

    interface Fetcher {
        byte[] fetch(String url) throws IOException;
    }

    private final Fetcher fetcher;

    public EmailInlineImageEmbedder() {
        this(EmailInlineImageEmbedder::download);
    }

    EmailInlineImageEmbedder(Fetcher fetcher) {
        this.fetcher = fetcher;
    }

    public Result embed(String html) {
        if (html == null || html.isEmpty()) {
            return new Result(html, Collections.emptyList());
        }
        Map<String, InlineImage> byUrl = new LinkedHashMap<>();
        int totalBytes = 0;
        Matcher matcher = IMG_SRC.matcher(html);
        StringBuffer out = new StringBuffer(html.length());
        while (matcher.find()) {
            String url = matcher.group(2).replace("&amp;", "&");
            URI mediaUri;
            try {
                mediaUri = URI.create(url);
            } catch (IllegalArgumentException invalid) {
                continue;
            }
            if (!BlogIdentity.isMediaHost(mediaUri.getHost()) || mediaUri.getRawUserInfo() != null
                    || (mediaUri.getPort() != -1 && mediaUri.getPort() != 443)) {
                continue;
            }
            InlineImage image = byUrl.get(url);
            if (image == null && !byUrl.containsKey(url) && byUrl.size() < MAX_IMAGES) {
                image = fetchInline(url, byUrl.size() + 1, MAX_TOTAL_BYTES - totalBytes);
                byUrl.put(url, image);
                if (image != null) {
                    totalBytes += image.getBytes().length;
                }
            }
            String src = image == null ? matcher.group(2) : "cid:" + image.getContentId();
            matcher.appendReplacement(out, Matcher.quoteReplacement(matcher.group(1) + src + matcher.group(3)));
        }
        matcher.appendTail(out);
        List<InlineImage> images = new ArrayList<>();
        for (InlineImage image : byUrl.values()) {
            if (image != null) {
                images.add(image);
            }
        }
        return new Result(out.toString(), images);
    }

    private InlineImage fetchInline(String url, int index, int remainingBytes) {
        String variant = emailVariant(url);
        try {
            byte[] bytes = fetcher.fetch(variant);
            String contentType = sniff(bytes);
            if (contentType == null) {
                log.warn("邮件内嵌图片不是可识别的图片，保留原链接: {}", variant);
                return null;
            }
            if (bytes.length > MAX_IMAGE_BYTES || bytes.length > remainingBytes) {
                log.warn("邮件内嵌图片过大，保留原链接: {} ({} bytes)", variant, bytes.length);
                return null;
            }
            return new InlineImage("comment-img-" + index + "@example.com", contentType, bytes);
        } catch (Exception e) {
            log.warn("邮件内嵌图片下载失败，保留原链接: {} ({})", variant, e.getMessage());
            return null;
        }
    }

    /** GIF 保留原图以免丢动画；其余一律取七牛缩略 JPEG。 */
    static String emailVariant(String url) {
        int query = url.indexOf('?');
        String base = query >= 0 ? url.substring(0, query) : url;
        if (base.toLowerCase().endsWith(".gif")) {
            return base;
        }
        return base + EMAIL_VARIANT;
    }

    static String sniff(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            return null;
        }
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8) {
            return "image/jpeg";
        }
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
            return "image/png";
        }
        String head = new String(bytes, 0, 12, StandardCharsets.US_ASCII);
        if (head.startsWith("GIF8")) {
            return "image/gif";
        }
        if (head.startsWith("RIFF") && head.endsWith("WEBP")) {
            return "image/webp";
        }
        return null;
    }

    private static byte[] download(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(TIMEOUT_MILLIS);
            connection.setReadTimeout(TIMEOUT_MILLIS);
            connection.setRequestProperty("Referer", BlogIdentity.siteUrl() + "/");
            connection.setRequestProperty("User-Agent", "total-blog-mailer/1.0");
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + status);
            }
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream(64 * 1024);
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    output.write(buffer, 0, read);
                    if (output.size() > MAX_IMAGE_BYTES) {
                        throw new IOException("larger than " + MAX_IMAGE_BYTES + " bytes");
                    }
                }
                return output.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }

    public static final class Result {
        private final String html;
        private final List<InlineImage> images;

        Result(String html, List<InlineImage> images) {
            this.html = html;
            this.images = images;
        }

        public String getHtml() {
            return html;
        }

        public List<InlineImage> getImages() {
            return images;
        }
    }

    public static final class InlineImage {
        private final String contentId;
        private final String contentType;
        private final byte[] bytes;

        InlineImage(String contentId, String contentType, byte[] bytes) {
            this.contentId = contentId;
            this.contentType = contentType;
            this.bytes = bytes;
        }

        public String getContentId() {
            return contentId;
        }

        public String getContentType() {
            return contentType;
        }

        public byte[] getBytes() {
            return bytes;
        }
    }
}
