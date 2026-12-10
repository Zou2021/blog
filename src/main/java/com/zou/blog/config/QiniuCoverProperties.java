package com.zou.blog.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 后台用到的七牛空间：缩略图选择器读取的封面目录，以及文章正文粘贴图片的上传目录。
 *
 * 空间和域名通过环境变量配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "qiniu")
public class QiniuCoverProperties {

    private String accessKey;
    private String secretKey;
    private Cover cover = new Cover();
    private Image image = new Image();

    @Data
    public static class Cover {
        private String bucket = "";
        private String prefix = "blog_cover/";
        private String domain = "";
        /** 列表结果缓存时长。新传的封面最迟这么久后出现，选择器里也可以手动刷新。 */
        private Duration cacheTtl = Duration.ofMinutes(10);
    }

    /** 文章正文里粘贴 / 拖入的图片。命名为 img/uuid.扩展名。 */
    @Data
    public static class Image {
        private String bucket = "";
        private String prefix = "img/";
        private String domain = "";
        /** 单张上限。要和 blog.yml 里的 spring.servlet.multipart.max-file-size 一致。 */
        private long maxBytes = 20L * 1024 * 1024;
        /** 附件管理删除图片前，验证码发到这个邮箱 */
        private String deleteCodeEmail = "";
        /** 访客在留言里上传的照片，和博主自己的 img/ 分开放，附件管理不会列出它们 */
        private String commentPrefix = "comment-img/";
        /** 访客照片单张上限。浏览器端已把长边压到 1600px，正常只有几百 KB；GIF 不压，靠这个兜底 */
        private long commentMaxBytes = 5L * 1024 * 1024;
    }
}
