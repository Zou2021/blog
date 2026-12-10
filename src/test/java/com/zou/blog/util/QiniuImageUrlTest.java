package com.zou.blog.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QiniuImageUrlTest {

    @Test
    void externalImagesAreRequestedWithoutReferrerSoHotlinkProtectionLetsThemThrough() {
        // CSDN 防盗链：带本站 Referer 一律 403，不带时正常
        String csdn = "<p>图</p><img src=\"https://img-blog.csdnimg.cn/0e0277074d5747d08133771bf6950161.png#pic_center\" alt=\"\">";
        assertEquals("<p>图</p><img referrerpolicy=\"no-referrer\" src=\"https://img-blog.csdnimg.cn/0e0277074d5747d08133771bf6950161.png#pic_center\" alt=\"\">",
                QiniuImageUrl.externalImagesWithoutReferrer(csdn));
        // 站内图床要靠 Referer 白名单，不能动；站内地址、相对地址也不动
        for (String own : new String[]{
                "<img src=\"https://media.example.com/img/a.png?imageMogr2/thumbnail/1080x\">",
                "<img src=\"https://assets.example.com/a.png\">",
                "<img src=\"http://localhost:8091/static/img/emoji/sun.png\">",
                "<img src=\"/static/img/bot.png\">"}) {
            assertEquals(own, QiniuImageUrl.externalImagesWithoutReferrer(own));
        }
        // 已经写了策略的不重复加；data-src 不算 src；大小写不敏感
        String already = "<img referrerpolicy=\"origin\" src=\"https://uploadfiles.nowcoder.com/a.png\">";
        assertEquals(already, QiniuImageUrl.externalImagesWithoutReferrer(already));
        String lazyOwn = "<img data-src=\"https://img-blog.csdnimg.cn/x.png\" src=\"https://media.example.com/y.png\">";
        assertEquals(lazyOwn, QiniuImageUrl.externalImagesWithoutReferrer(lazyOwn));
        assertTrue(QiniuImageUrl.externalImagesWithoutReferrer("<IMG SRC='http://uploadfiles.nowcoder.com/a.png'>")
                .startsWith("<IMG referrerpolicy=\"no-referrer\" SRC="));
    }

    @Test
    void addsProcessingParamsToBareQiniuImages() {
        String out = QiniuImageUrl.rewriteImages(
                "<p>看这张</p><img src=\"https://media.example.com/other/5K2A7098.jpg\">");
        assertTrue(out.contains("5K2A7098.jpg?imageMogr2/thumbnail/1080x/quality/78/format/webp/ignore-error/1"), out);
    }

    @Test
    void neverStacksParamsOnImagesThatAlreadyHaveThem() {
        String already = "<img src=\"https://media.example.com/blog_cover/1.jpg"
                + "?imageMogr2/thumbnail/720x/quality/75/format/webp\">";
        assertEquals(already, QiniuImageUrl.rewriteImages(already));
    }

    @Test
    void alwaysAppendsIgnoreErrorSoOversizedOriginalsStillRender() {
        // 七牛对超大原图返回 400 而不是图片；没有 ignore-error/1 时留言板那张 34MB 的
        // 照片会直接裂掉。这条锁住这个参数不能被删。
        assertTrue(QiniuImageUrl.withParams("https://media.example.com/other/5K2A7098.jpg")
                .endsWith("/ignore-error/1"));
    }

    @Test
    void alsoCompressesPhotosOnTheChatQiniuBucket() {
        // 留言板早期有评论照片贴的是 assets.example.com 的原图，单张 1.1~1.3 MB（2026-09-24 实测）
        String out = QiniuImageUrl.rewriteImages(
                "<img src=\"https://assets.example.com/files/2026/08/12/df2597f6.jpg\">"
                        + "<script src=\"https://assets.example.com/static-lib/vue@2/vue.min.js\"></script>");
        assertTrue(out.contains("df2597f6.jpg?imageMogr2/thumbnail/1080x/quality/78/format/webp/ignore-error/1"), out);
        assertTrue(out.contains("vue.min.js\"></script>"), "只改 <img>，同域名的前端库不能被加参数");
    }

    @Test
    void leavesOtherHostsAlone() {
        String other = "<img src=\"http://localhost:8091/static/img/emoji/laugh.png\">"
                + "<img src=\"https://q1.qlogo.cn/g?b=qq&nk=100000001&s=100\">";
        assertEquals(other, QiniuImageUrl.rewriteImages(other));
    }

    @Test
    void onlyTouchesImgSrcSoCommentAvatarsKeepTheirExactUrl() {
        // 身份标签靠 avatar 精确等于保留头像来判定，重写只作用于正文 HTML 的 <img>，
        // 这里确认纯文本形式的头像 URL 不会被改动。
        String plain = "https://media.example.com/img/zxf-hq/mine.jpg";
        assertEquals(plain, QiniuImageUrl.rewriteImages(plain));
        assertEquals(CommentOrigin.OWNER_AVATAR, plain);
    }

    @Test
    void commentPhotosOfferSmallerWidthsButKeepTheFullSizeSrcForThePreview() {
        // 2026-10-02：留言板手机上照片最多显示 220px 宽，却按 1080 宽下载（一张 130～160 KB）
        String photo = "https://media.example.com/comment-img/202609/a.jpg";
        String out = QiniuImageUrl.rewriteCommentImages("<img src=\"" + photo + "\" alt=\"评论图片\">");
        assertTrue(out.contains("src=\"" + photo + "?imageMogr2/thumbnail/1080x/quality/78/format/webp/ignore-error/1\""), out);
        assertTrue(out.contains("srcset=\"" + photo + "?imageMogr2/thumbnail/480x/quality/78/format/webp/ignore-error/1 480w, "
                + photo + "?imageMogr2/thumbnail/720x/quality/78/format/webp/ignore-error/1 720w, "
                + photo + "?imageMogr2/thumbnail/1080x/quality/78/format/webp/ignore-error/1 1080w\""), out);
        assertTrue(out.contains("sizes=\"(max-width: 768px) 240px, 320px\" alt=\"评论图片\">"), out);

        // 已经带参数的、别的域名的都不动
        String already = "<img src=\"" + photo + "?imageMogr2/thumbnail/600x\">";
        assertEquals(already, QiniuImageUrl.rewriteCommentImages(already));
        String emoji = "<img src=\"http://localhost:8091/static/img/emoji/laugh.png\">";
        assertEquals(emoji, QiniuImageUrl.rewriteCommentImages(emoji));
    }

    @Test
    void handlesNullAndUnrelatedContentCheaply() {
        assertEquals(null, QiniuImageUrl.rewriteImages(null));
        assertEquals("", QiniuImageUrl.rewriteImages(""));
        assertEquals("<p>没有图</p>", QiniuImageUrl.rewriteImages("<p>没有图</p>"));
    }

    @Test
    void avatarDisplayUrlUsesThumbnailButIdentityStillReadsTheStoredAvatar() {
        String thumb = QiniuImageUrl.avatar(CommentOrigin.SPOUSE_AVATAR);
        assertEquals(CommentOrigin.SPOUSE_AVATAR
                + "?imageMogr2/thumbnail/120x/quality/80/format/webp/ignore-error/1", thumb);

        com.zou.blog.model.domain.Comments comment = new com.zou.blog.model.domain.Comments();
        comment.setAvatar(CommentOrigin.SPOUSE_AVATAR);
        assertEquals(thumb, comment.getAvatarThumb());
        // 展示地址只是派生值，原字段不变，身份判定照旧
        assertEquals(CommentOrigin.SPOUSE_AVATAR, comment.getAvatar());
        assertEquals(true, CommentOrigin.isSpouseAvatar(comment.getAvatar()));
    }

    @Test
    void avatarLeavesQqAndAlreadyProcessedUrlsAlone() {
        String qq = "https://q1.qlogo.cn/g?b=qq&nk=100000001&s=100";
        assertEquals(qq, QiniuImageUrl.avatar(qq));
        String processed = "https://media.example.com/img/a.jpg?imageMogr2/thumbnail/60x";
        assertEquals(processed, QiniuImageUrl.avatar(processed));
        assertEquals(null, QiniuImageUrl.avatar(null));
    }
    @Test
    void gifAndSvgKeepTheirNativeFormatsInArticlesAndReplies() {
        for (String extension : new String[] {"gif", "svg", "GIF"}) {
            String html = "<img src=\"https://media.example.com/img/native." + extension + "\">";
            assertEquals(html, QiniuImageUrl.rewriteImages(html));
            assertEquals(html, QiniuImageUrl.rewriteCommentImages(html));
        }
    }

}
