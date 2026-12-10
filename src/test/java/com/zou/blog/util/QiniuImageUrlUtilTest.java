package com.zou.blog.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QiniuImageUrlUtilTest {

    private static final String OPERATION =
            "imageMogr2/thumbnail/720x/quality/75/format/webp";

    @Test
    void addsTheHomeThumbnailOperationToTheConfiguredQiniuHost() {
        assertEquals(
                "https://media.example.com/images/cover.jpg?" + OPERATION,
                QiniuImageUrlUtil.homeThumbnail(
                        "https://media.example.com/images/cover.jpg"));
    }

    @Test
    void keepsExistingQueryParametersAndFragment() {
        assertEquals(
                "https://media.example.com/images/cover.jpg?v=1&style=light&"
                        + OPERATION + "#cover",
                QiniuImageUrlUtil.homeThumbnail(
                        "https://media.example.com/images/cover.jpg"
                                + "?v=1&style=light#cover"));
    }

    @Test
    void replacesAnExistingImageMogrOperation() {
        assertEquals(
                "https://media.example.com/images/cover.jpg?v=2&"
                        + OPERATION + "#preview",
                QiniuImageUrlUtil.homeThumbnail(
                        "https://media.example.com/images/cover.jpg"
                                + "?imageMogr2/thumbnail/160x/quality/40&v=2#preview"));
    }

    @Test
    void rejectsLookalikeUserInfoAndOtherHosts() {
        String lookalike =
                "https://media.example.com.evil.example/images/cover.jpg";
        String userInfoDeception =
                "https://media.example.com@evil.example/images/cover.jpg";
        String otherHost = "https://cdn.example.com/images/cover.jpg";

        assertEquals(lookalike, QiniuImageUrlUtil.homeThumbnail(lookalike));
        assertEquals(userInfoDeception,
                QiniuImageUrlUtil.homeThumbnail(userInfoDeception));
        assertEquals(otherHost, QiniuImageUrlUtil.homeThumbnail(otherHost));
    }

    @Test
    void cardSrcsetOffersThreeWidthsWhoseLargestIsTheSrcItself() {
        String original = "https://media.example.com/blog_cover/103.jpg";
        String expected = "https://media.example.com/blog_cover/103.jpg?imageMogr2/thumbnail/480x/quality/75/format/webp 480w, "
                + "https://media.example.com/blog_cover/103.jpg?imageMogr2/thumbnail/600x/quality/75/format/webp 600w, "
                + "https://media.example.com/blog_cover/103.jpg?imageMogr2/thumbnail/720x/quality/75/format/webp 720w";
        assertEquals(expected, QiniuImageUrlUtil.cardSrcset(original));
        // 首页传进来的已经是 720 缩略图地址：结果一样，720 档和 src 是同一个地址，选中它不会重复下载
        assertEquals(expected, QiniuImageUrlUtil.cardSrcset(QiniuImageUrlUtil.homeThumbnail(original)));
        assertTrue(expected.endsWith(QiniuImageUrlUtil.homeThumbnail(original) + " 720w"));
    }

    @Test
    void cardSrcsetIsOmittedForOtherHostsAndUnparseableUrls() {
        assertNull(QiniuImageUrlUtil.cardSrcset(null));
        assertNull(QiniuImageUrlUtil.cardSrcset(""));
        assertNull(QiniuImageUrlUtil.cardSrcset("https://cdn.example.com/cover.jpg"));
        assertNull(QiniuImageUrlUtil.cardSrcset("https://media.example.com.evil.example/cover.jpg"));
        // srcset 用逗号分隔候选，地址里带逗号或空格会被拆错
        assertNull(QiniuImageUrlUtil.cardSrcset("https://media.example.com/a,b.jpg"));
    }

    @Test
    void leavesNullEmptyAndRelativeValuesUntouched() {
        assertNull(QiniuImageUrlUtil.homeThumbnail(null));
        assertEquals("", QiniuImageUrlUtil.homeThumbnail(""));
        assertEquals("   ", QiniuImageUrlUtil.homeThumbnail("   "));
        assertEquals("/images/cover.jpg",
                QiniuImageUrlUtil.homeThumbnail("/images/cover.jpg"));
    }
}
