package com.zou.blog.service.cover;

import com.zou.blog.config.QiniuCoverProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QiniuCoverServiceTest {

    private FakeLister lister;
    private MutableClock clock;
    private QiniuCoverProperties properties;
    private QiniuCoverService service;

    @BeforeEach
    void setUp() {
        lister = new FakeLister();
        clock = new MutableClock(Instant.parse("2026-09-22T00:00:00Z"));
        properties = new QiniuCoverProperties();
        service = new QiniuCoverService(lister, properties, clock);
    }

    @Test
    void listsAllTwoHundredCoversInNumericOrderAndSkipsTheFolderPlaceholder() {
        // 与线上 test-blog-bucket/blog_cover/ 的真实形态一致：七牛按字典序返回，外加一个目录占位对象。
        List<CoverObjectLister.StoredObject> objects = new ArrayList<>();
        objects.add(new CoverObjectLister.StoredObject("blog_cover/", "application/qiniu-object-manager"));
        List<String> names = new ArrayList<>();
        for (int i = 1; i <= 200; i++) names.add(i + ".jpg");
        Collections.sort(names);
        for (String name : names) {
            objects.add(new CoverObjectLister.StoredObject("blog_cover/" + name, "image/jpeg"));
        }
        lister.objects = objects;

        List<QiniuCoverService.Cover> covers = service.listCovers(false);

        assertEquals(200, covers.size());
        assertEquals("1.jpg", covers.get(0).getName());
        assertEquals("2.jpg", covers.get(1).getName());
        assertEquals("10.jpg", covers.get(9).getName());
        assertEquals("200.jpg", covers.get(199).getName());
        assertEquals("test-blog-bucket", lister.lastBucket);
        assertEquals("blog_cover/", lister.lastPrefix);
    }

    @Test
    void storesTheOriginalUrlAndPreviewsThroughQiniuImageProcessing() {
        lister.objects = Collections.singletonList(
                new CoverObjectLister.StoredObject("blog_cover/17.jpg", "image/jpeg"));

        QiniuCoverService.Cover cover = service.listCovers(false).get(0);

        // 与历史 article_thumbnail 的写法完全相同：保存逻辑不变。
        assertEquals("https://media.example.com/blog_cover/17.jpg", cover.getUrl());
        assertEquals("https://media.example.com/blog_cover/17.jpg?"
                + "imageMogr2/thumbnail/300x/quality/70/format/webp/ignore-error/1", cover.getPreviewUrl());
        assertTrue(cover.getPreviewUrl().endsWith("/ignore-error/1"),
                "七牛对超限原图直接返回 400，ignore-error/1 必须保留在末尾");
    }

    @Test
    void ignoresNonImagesAndEncodesUnusualFileNames() {
        properties.getCover().setDomain("https://media.example.com/");
        lister.objects = Arrays.asList(
                new CoverObjectLister.StoredObject("blog_cover/readme.txt", "text/plain"),
                new CoverObjectLister.StoredObject("blog_cover/no-mime.jpg", null),
                new CoverObjectLister.StoredObject("blog_cover/夜 景.png", "image/png"),
                new CoverObjectLister.StoredObject("blog_cover/3.webp", "IMAGE/WEBP"));

        List<QiniuCoverService.Cover> covers = service.listCovers(false);

        assertEquals(Arrays.asList("3.webp", "夜 景.png"),
                covers.stream().map(QiniuCoverService.Cover::getName).collect(Collectors.toList()));
        assertEquals("https://media.example.com/blog_cover/%E5%A4%9C%20%E6%99%AF.png", covers.get(1).getUrl());
    }

    @Test
    void cachesTheListingUntilTheTtlExpiresOrARefreshIsRequested() {
        lister.objects = Collections.singletonList(
                new CoverObjectLister.StoredObject("blog_cover/1.jpg", "image/jpeg"));

        List<QiniuCoverService.Cover> first = service.listCovers(false);
        assertSame(first, service.listCovers(false));
        assertEquals(1, lister.calls);

        service.listCovers(true);
        assertEquals(2, lister.calls);

        clock.advance(properties.getCover().getCacheTtl().plusSeconds(1));
        service.listCovers(false);
        assertEquals(3, lister.calls);
    }

    @Test
    void listingFailuresReachTheCallerInsteadOfPretendingTheDirectoryIsEmpty() {
        lister.failure = new CoverListingException("读取七牛封面目录失败（HTTP 401）");

        CoverListingException error = assertThrows(CoverListingException.class,
                () -> service.listCovers(false));
        assertEquals("读取七牛封面目录失败（HTTP 401）", error.getMessage());
    }

    private static final class FakeLister implements CoverObjectLister {
        List<StoredObject> objects = Collections.emptyList();
        CoverListingException failure;
        String lastBucket;
        String lastPrefix;
        int calls;

        @Override
        public List<StoredObject> list(String bucket, String prefix) {
            calls++;
            lastBucket = bucket;
            lastPrefix = prefix;
            if (failure != null) throw failure;
            return objects;
        }
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
