package com.zou.blog.service.image;

import com.zou.blog.config.QiniuCoverProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 访客在留言里上传的照片：传到七牛 comment-img/年月/uuid.扩展名，返回外链。
 *
 * <p>留言提交后本来就是「待审核」，要等 AI 审核（能看图，含表情包最多 4 张）通过才显示，
 * 所以照片不用另外加审核规则。niu 域名有防盗链，照片只能在本站页面里显示。</p>
 */
@Service
public class CommentPhotoService {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");
    private static final ZoneId CHINA = ZoneId.of("Asia/Shanghai");

    private final QiniuCoverProperties properties;
    private final ImageObjectStore store;
    private final CommentPhotoRateLimiter rateLimiter;
    private final Clock clock;

    @Autowired
    public CommentPhotoService(QiniuCoverProperties properties, ImageObjectStore store,
                               CommentPhotoRateLimiter rateLimiter) {
        this(properties, store, rateLimiter, Clock.systemUTC());
    }

    CommentPhotoService(QiniuCoverProperties properties, ImageObjectStore store,
                        CommentPhotoRateLimiter rateLimiter, Clock clock) {
        this.properties = properties;
        this.store = store;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    /**
     * @param client 用来限流的访客标识（IP）
     * @return 图片外链
     */
    public String upload(byte[] content, String client) {
        QiniuCoverProperties.Image config = properties.getImage();
        if (content == null || content.length == 0) {
            throw new ImageUploadException("没有收到图片");
        }
        if (content.length > config.getCommentMaxBytes()) {
            throw new TooLargeException("图片超过 " + (config.getCommentMaxBytes() / 1024 / 1024) + " MB，换一张小一点的吧");
        }
        ArticleImageService.ImageFormat format = ArticleImageService.ImageFormat.sniff(content);
        if (format == null || format == ArticleImageService.ImageFormat.BMP) {
            throw new ImageUploadException("只支持 JPG、PNG、GIF、WebP 图片");
        }
        rateLimiter.acquire(client);
        String month = clock.instant().atZone(CHINA).format(MONTH);
        String key = config.getCommentPrefix() + month + "/" + UUID.randomUUID() + "." + format.extension;
        store.put(config.getBucket(), key, content, format.contentType);
        return ImageUrlKeys.toUrl(config.getDomain(), key);
    }

    public static final class TooLargeException extends ImageUploadException {
        public TooLargeException(String message) {
            super(message);
        }
    }
}
