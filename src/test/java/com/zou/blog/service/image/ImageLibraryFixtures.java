package com.zou.blog.service.image;

import com.zou.blog.config.QiniuCoverProperties;

import java.util.ArrayList;
import java.util.List;

/** 给后台布局快照造一组像真的附件：长文件名、子目录、各种引用状态。 */
public final class ImageLibraryFixtures {

    private ImageLibraryFixtures() {
    }

    public static List<ImageLibraryService.LibraryImage> sample() {
        QiniuCoverProperties.Image config = new QiniuCoverProperties().getImage();
        long now = 1_790_000_000_000L;
        List<ImageLibraryService.LibraryImage> images = new ArrayList<>();

        ImageReferences article = new ImageReferences();
        article.addArticle(new ImageReferences.ArticleRef(12,
                "Spring Boot 2.7 聚合工程在 1.7G 小内存服务器上的内存调优实录：从 OOM 到稳定运行三十五天", 0));
        article.addArticle(new ImageReferences.ArticleRef(13, "回收站里的旧文章", 2));
        images.add(image(config, "img/5a8f4c61-f1cc-4f75-85e5-92c340c0e204.png", 482_113, now, article));

        ImageReferences site = new ImageReferences();
        for (int i = 0; i < 451; i++) {
            site.addCommentAvatar();
        }
        site.addSiteFile("templates/themes/pinghsu/post.html");
        images.add(image(config, "img/zxf-hq/mine.jpg", 31_020, now - 86_400_000L * 400, site));

        images.add(image(config, "img/微信图片_20260905175251_71_2-超长的文件名用来检查卡片里会不会撑破布局.png",
                3_402_114, now - 3_600_000L, ImageReferences.NONE));

        ImageReferences comment = new ImageReferences();
        comment.addComment(2621);
        images.add(image(config, "img/image-20260304142447234.png", 12_400, now - 7_200_000L, comment));
        for (int i = 0; i < 8; i++) {
            images.add(image(config, "img/" + i + "c1d0bb6-90955-311ce-48368c0eafe172c.jpg", 90_000L * (i + 1),
                    now - 86_400_000L * (i + 2), ImageReferences.NONE));
        }
        return images;
    }

    private static ImageLibraryService.LibraryImage image(QiniuCoverProperties.Image config, String key, long size,
                                                          long putTime, ImageReferences refs) {
        return new ImageLibraryService.LibraryImage(
                new ImageObjectStore.StoredImage(key, size, putTime, "image/png"), config, refs);
    }
}
