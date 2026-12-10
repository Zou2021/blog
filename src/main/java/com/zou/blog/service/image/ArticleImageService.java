package com.zou.blog.service.image;

import com.zou.blog.config.QiniuCoverProperties;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * 文章编辑器里粘贴 / 拖入的图片：传到七牛 img/ 目录，返回可以直接写进 Markdown 的外链。
 *
 * <p>文章里只存这个 URL；渲染时 {@code QiniuImageUrl} 会照常补上缩略参数。</p>
 *
 * <p>类型只认文件头，不认浏览器报的文件名和 MIME：截图粘贴时文件名是浏览器编的（image.png），
 * 而改个后缀就能把任意文件伪装成图片。</p>
 */
@Service
public class ArticleImageService {

    private final QiniuCoverProperties properties;
    private final ImageObjectStore store;

    public ArticleImageService(QiniuCoverProperties properties, ImageObjectStore store) {
        this.properties = properties;
        this.store = store;
    }

    /** @return 图片外链，如 https://media.example.com/img/3f2c…e1.png */
    public String upload(byte[] content) {
        QiniuCoverProperties.Image config = properties.getImage();
        if (content == null || content.length == 0) {
            throw new ImageUploadException("没有收到图片内容");
        }
        if (content.length > config.getMaxBytes()) {
            throw new ImageUploadException("图片超过 " + (config.getMaxBytes() / 1024 / 1024) + " MB，请压缩后再传");
        }
        ImageFormat format = ImageFormat.sniff(content);
        if (format == null) {
            throw new ImageUploadException("只支持 PNG、JPG、GIF、WebP、BMP 图片");
        }
        String key = config.getPrefix() + UUID.randomUUID() + "." + format.extension;
        store.put(config.getBucket(), key, content, format.contentType);
        return trimTrailingSlash(config.getDomain()) + "/" + key;
    }

    /** Generated vectors/animations are validated and retained byte-for-byte, including alpha. */
    public String uploadGenerated(com.total.ai.GeneratedImageMedia media) {
        try{media=com.total.ai.GeneratedImageMedia.inspect(media.bytes);}catch(java.io.IOException invalid){throw new ImageUploadException("生成的图片格式无效或包含不安全内容");}
        QiniuCoverProperties.Image config=properties.getImage();
        String key=config.getPrefix()+UUID.randomUUID()+"."+media.extension;
        store.put(config.getBucket(),key,media.bytes,media.contentType);
        return trimTrailingSlash(config.getDomain())+"/"+key;
    }

    private static String trimTrailingSlash(String domain) {
        String value = domain.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    /** 按文件头识别的图片格式。 */
    enum ImageFormat {
        PNG("png", "image/png"),
        JPEG("jpg", "image/jpeg"),
        GIF("gif", "image/gif"),
        WEBP("webp", "image/webp"),
        BMP("bmp", "image/bmp");

        final String extension;
        final String contentType;

        ImageFormat(String extension, String contentType) {
            this.extension = extension;
            this.contentType = contentType;
        }

        static ImageFormat sniff(byte[] b) {
            if (startsWith(b, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
                return PNG;
            }
            if (startsWith(b, 0, 0xFF, 0xD8, 0xFF)) {
                return JPEG;
            }
            if (startsWith(b, 0, 'G', 'I', 'F', '8')) {
                return GIF;
            }
            if (startsWith(b, 0, 'R', 'I', 'F', 'F') && startsWith(b, 8, 'W', 'E', 'B', 'P')) {
                return WEBP;
            }
            if (startsWith(b, 0, 'B', 'M') && b.length > 26) {
                return BMP;
            }
            return null;
        }

        private static boolean startsWith(byte[] data, int offset, int... signature) {
            if (data.length < offset + signature.length) {
                return false;
            }
            for (int i = 0; i < signature.length; i++) {
                if ((data[offset + i] & 0xFF) != signature[i]) {
                    return false;
                }
            }
            return true;
        }
    }
}
