package com.zou.blog.service;

import com.zou.blog.util.BlogIdentity;
import com.zou.blog.util.DogetuStickerUrl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.net.ssl.HttpsURLConnection;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Downloads trusted comment stickers and converts them to image data URLs.
 *
 * <p>The multimodal provider intentionally rejects remote image URLs. This
 * resolver keeps remote fetching inside the application, restricts it to the
 * owner-controlled trusted image hosts, validates the actual file signature, and
 * enforces the provider's image limits before Base64 encoding.</p>
 */
@Slf4j
@Component
public class CommentImageDataUrlResolver {

    static final int MAX_IMAGES = 4;
    static final int MAX_IMAGE_BYTES = 20 * 1024 * 1024;
    static final int MAX_TOTAL_IMAGE_BYTES = MAX_IMAGES * MAX_IMAGE_BYTES;
    private static final int DOWNLOAD_TIMEOUT_MILLIS = 15000;
    private static final int MAX_GIF_PIXELS = 20_000_000;
    private static final Pattern HTTPS_IMAGE_URL_CANDIDATE = Pattern.compile(
            "https://[^\\s<>\\\"'\\]\\)]+",
            Pattern.CASE_INSENSITIVE);
    /** 图床防盗链要求的来源站点。 */
    private static final String DOWNLOAD_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                    + "AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/138.0.0.0 Safari/537.36 total-blog/2.0";

    /**
     * Resolves at most four trusted remote sticker URLs to Base64 data URLs.
     */
    public List<String> resolveAll(List<String> imageUrls) {return resolve(imageUrls,false);}
    public List<String> resolveOriginalAll(List<String> imageUrls) {return resolve(imageUrls,true);}
    private List<String> resolve(List<String> imageUrls,boolean original) {
        if (imageUrls == null || imageUrls.isEmpty()) {
            return Collections.emptyList();
        }
        if (imageUrls.size() > MAX_IMAGES) {
            throw new ImageInputException(
                    "ZXFHQ_IMAGE_COUNT_EXCEEDED",
                    "图片数量超过 4 张");
        }

        List<String> dataUrls = new ArrayList<>(imageUrls.size());
        long totalBytes = 0;
        for (String imageUrl : imageUrls) {
            URI uri = validateTrustedUri(imageUrl);
            byte[] downloaded = downloadTrustedImage(uri);
            ImagePayload payload;
            if(isGif(downloaded)){
                if(original)payload=new ImagePayload("image/gif",downloaded);
                else try {
                    String preview=com.total.ai.ImageReferencePreview.forVision("data:image/gif;base64,"+Base64.getEncoder().encodeToString(downloaded));
                    payload=new ImagePayload("image/png",Base64.getDecoder().decode(preview.substring(preview.indexOf(',')+1)));
                } catch(Exception unsupported){payload=normalizeImage(downloaded);}
            }
            else if(original&&new String(downloaded,0,Math.min(downloaded.length,512),java.nio.charset.StandardCharsets.UTF_8).trim().matches("(?s)^(?:<svg|<\\?xml).*")){try{com.total.ai.GeneratedImageMedia media=com.total.ai.GeneratedImageMedia.inspect(downloaded);payload=new ImagePayload(media.contentType,media.bytes);}catch(java.io.IOException e){throw new ImageInputException("INVALID_IMAGE","SVG文件无效或不安全");}}
            else payload=normalizeImage(downloaded);
            if (payload.bytes.length > MAX_IMAGE_BYTES) {
                throw new ImageInputException(
                        "ZXFHQ_IMAGE_TOO_LARGE",
                        "单张图片超过 20 MiB");
            }
            totalBytes += payload.bytes.length;
            if (totalBytes > MAX_TOTAL_IMAGE_BYTES) {
                throw new ImageInputException(
                        "ZXFHQ_IMAGE_TOTAL_TOO_LARGE",
                        "图片合计超过 80 MiB");
            }
            dataUrls.add("data:" + payload.mediaType + ";base64,"
                    + Base64.getEncoder().encodeToString(payload.bytes));
        }
        return dataUrls;
    }

    /**
     * Extracts trusted image URLs from comment HTML, escaped HTML or markers.
     * Host and scheme validation is shared with the downloader so extraction
     * cannot accidentally broaden the network boundary.
     */
    public static List<String> extractTrustedImageUrls(
            String rawContent,
            int maxImages) {
        if (rawContent == null || rawContent.trim().isEmpty() || maxImages <= 0) {
            return Collections.emptyList();
        }

        String decoded = com.zou.blog.util.CommentContentHtml
                .decodeEntitiesRecursively(rawContent);
        decoded = DogetuStickerUrl.replaceTokens(decoded, url -> url);
        Matcher matcher = HTTPS_IMAGE_URL_CANDIDATE.matcher(decoded);
        Set<String> uniqueUrls = new LinkedHashSet<>();
        while (matcher.find() && uniqueUrls.size() < maxImages) {
            String candidate = canonicalTrustedImageUrl(matcher.group());
            if (candidate != null) {
                uniqueUrls.add(candidate);
            }
        }
        return new ArrayList<>(uniqueUrls);
    }

    /**
     * Accepts only exact HTTPS hosts on the default TLS port. Dogetu remains
     * restricted to its canonical sticker path; the two owner-controlled
     * media domains may serve images from any absolute path.
     */
    public static boolean isTrustedImageUrl(String imageUrl) {
        return canonicalTrustedImageUrl(imageUrl) != null;
    }

    public static String canonicalTrustedImageUrl(String imageUrl) {
        try {
            URI url = trustedUri(new URI(imageUrl));
            return url == null ? null : url.toString();
        } catch (URISyntaxException | NullPointerException e) {
            return null;
        }
    }

    private static URI trustedUri(URI uri) {
        String sticker = DogetuStickerUrl.canonical(uri.toString());
        if (sticker != null) return URI.create(sticker);
        String host = uri.getHost();
        String path = uri.getRawPath();
        if ("https".equalsIgnoreCase(uri.getScheme()) && host != null
                && BlogIdentity.isMediaHost(host)
                && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443)
                && uri.getRawFragment() == null && path != null && path.startsWith("/")) {
            return uri;
        }
        return null;
    }

    private URI validateTrustedUri(String imageUrl) {
        try {
            URI uri = trustedUri(new URI(imageUrl));
            if (uri == null) {
                throw new ImageInputException(
                        "ZXFHQ_IMAGE_URL_UNTRUSTED",
                        "图片地址不在允许的安全来源范围内");
            }
            return uri;
        } catch (URISyntaxException | NullPointerException e) {
            throw new ImageInputException(
                    "ZXFHQ_IMAGE_URL_INVALID",
                    "图片地址格式无效");
        }
    }

    byte[] downloadTrustedImage(URI uri) {
        HttpsURLConnection connection = null;
        try {
            connection = (HttpsURLConnection) uri.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(DOWNLOAD_TIMEOUT_MILLIS);
            connection.setReadTimeout(DOWNLOAD_TIMEOUT_MILLIS);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Accept",
                    "image/png,image/jpeg,image/webp,image/gif;q=0.8");
            connection.setRequestProperty("User-Agent", DOWNLOAD_USER_AGENT);
            // 图床开了 Referer 防盗链：不带 Referer 一律 403。多模态审核/回复要把
            // 评论配图下载下来喂给模型，缺这一行会永久失败（ZXFHQ_IMAGE_HTTP_403），
            // 而定时任务还会每 30 分钟重试一次——实测两条评论各重试了 312 次。
            connection.setRequestProperty("Referer", BlogIdentity.siteUrl() + "/");

            int status = connection.getResponseCode();
            if (status != HttpsURLConnection.HTTP_OK) {
                throw new ImageInputException(
                        "ZXFHQ_IMAGE_HTTP_" + status,
                        "图片下载返回 HTTP " + status);
            }
            long contentLength = connection.getContentLengthLong();
            if (contentLength > MAX_IMAGE_BYTES) {
                throw new ImageInputException(
                        "ZXFHQ_IMAGE_TOO_LARGE",
                        "单张图片超过 20 MiB");
            }
            try (InputStream input = connection.getInputStream()) {
                return readBounded(input);
            }
        } catch (ImageInputException e) {
            throw e;
        } catch (IOException e) {
            log.warn("Trusted comment image download failed: host={}, error={}",
                    uri.getHost(), e.getMessage());
            throw new ImageInputException(
                    "ZXFHQ_IMAGE_DOWNLOAD_FAILED",
                    "图片下载失败：" + safeMessage(e));
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private byte[] readBounded(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(8192);
        byte[] buffer = new byte[8192];
        int read;
        int total = 0;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > MAX_IMAGE_BYTES) {
                throw new ImageInputException(
                        "ZXFHQ_IMAGE_TOO_LARGE",
                        "单张图片超过 20 MiB");
            }
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    ImagePayload normalizeImage(byte[] bytes) {
        if (isPng(bytes)) {
            return new ImagePayload("image/png", bytes);
        }
        if (isJpeg(bytes)) {
            return new ImagePayload("image/jpeg", bytes);
        }
        if (isWebp(bytes)) {
            return new ImagePayload("image/webp", bytes);
        }
        if (isGif(bytes)) {
            return convertGifToPng(bytes);
        }
        throw new ImageInputException(
                "ZXFHQ_IMAGE_FORMAT_UNSUPPORTED",
                "图片内容不是 PNG、JPEG、WebP 或可转换的 GIF");
    }

    private ImagePayload convertGifToPng(byte[] gifBytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(gifBytes));
            if (image == null) {
                throw new ImageInputException(
                        "ZXFHQ_IMAGE_DECODE_FAILED",
                        "GIF 图片无法解码");
            }
            long pixels = (long) image.getWidth() * image.getHeight();
            if (pixels <= 0 || pixels > MAX_GIF_PIXELS) {
                throw new ImageInputException(
                        "ZXFHQ_IMAGE_DIMENSIONS_INVALID",
                        "GIF 图片尺寸无效或过大");
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            if (!ImageIO.write(image, "png", output)) {
                throw new ImageInputException(
                        "ZXFHQ_IMAGE_CONVERSION_FAILED",
                        "GIF 图片无法转换为 PNG");
            }
            return new ImagePayload("image/png", output.toByteArray());
        } catch (ImageInputException e) {
            throw e;
        } catch (IOException e) {
            throw new ImageInputException(
                    "ZXFHQ_IMAGE_CONVERSION_FAILED",
                    "GIF 图片转换失败：" + safeMessage(e));
        }
    }

    private boolean isPng(byte[] bytes) {
        byte[] signature = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47,
                0x0D, 0x0A, 0x1A, 0x0A};
        return startsWith(bytes, signature);
    }

    private boolean isJpeg(byte[] bytes) {
        return bytes != null && bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF;
    }

    private boolean isWebp(byte[] bytes) {
        return bytes != null && bytes.length >= 12
                && "RIFF".equals(new String(
                        bytes, 0, 4, StandardCharsets.US_ASCII))
                && "WEBP".equals(new String(
                        bytes, 8, 4, StandardCharsets.US_ASCII));
    }

    private boolean isGif(byte[] bytes) {
        if (bytes == null || bytes.length < 6) {
            return false;
        }
        String signature = new String(
                bytes, 0, 6, StandardCharsets.US_ASCII)
                .toUpperCase(Locale.ROOT);
        return "GIF87A".equals(signature) || "GIF89A".equals(signature);
    }

    private boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes == null || bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static String safeMessage(Exception error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return error.getClass().getSimpleName();
        }
        return message.replaceAll("[\\r\\n\\t]+", " ").trim();
    }

    static final class ImagePayload {
        private final String mediaType;
        private final byte[] bytes;

        private ImagePayload(String mediaType, byte[] bytes) {
            this.mediaType = mediaType;
            this.bytes = bytes;
        }

        String getMediaType() {
            return mediaType;
        }

        byte[] getBytes() {
            return bytes;
        }
    }

    public static final class ImageInputException extends RuntimeException {
        private final String errorCode;

        private ImageInputException(String errorCode, String message) {
            super(message);
            this.errorCode = errorCode;
        }

        public String getErrorCode() {
            return errorCode;
        }
    }
}
