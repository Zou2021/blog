package com.zou.blog.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 留言板随机视频的目录来自 Hefollo，拉一次 3~6 秒。目录过期时不能让碰上的那个请求同步等
 * （2026-09-20~24 日志 /api/fun/video p95 3 秒），要先给旧目录、后台换新。
 */
class FunVideoFeedServiceTest {

    private static final String PAGE_A = "{\"url_path\":\"小姐姐竖屏视频/a.mp4\"}";
    private static final String PAGE_B = "{\"url_path\":\"小姐姐竖屏视频/b.mp4\"}";

    @Test
    void expiredCatalogIsServedImmediatelyAndRefreshedInTheBackground() {
        RestTemplate http = mock(RestTemplate.class);
        when(http.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok(PAGE_A), ResponseEntity.ok(PAGE_B));
        List<Runnable> background = new ArrayList<>();
        FunVideoFeedService service = new FunVideoFeedService(http, background::add);
        ReflectionTestUtils.setField(service, "sourceUrl", "https://hefollo.com/?dir");
        ReflectionTestUtils.setField(service, "catalogCacheTtlSeconds", 1800L);

        // 第一次没有旧目录，只能同步拉
        assertEquals("https://hefollo.com/%E5%B0%8F%E5%A7%90%E5%A7%90%E7%AB%96%E5%B1%8F%E8%A7%86%E9%A2%91/a.mp4",
                service.nextVideo().getVideoUrl());
        assertTrue(background.isEmpty());

        // 目录过期：请求立刻拿到旧目录，刷新排到后台，且并发多次只排一次
        ReflectionTestUtils.setField(service, "catalogLoadedAt", 0L);
        assertTrue(service.nextVideo().getVideoUrl().endsWith("/a.mp4"));
        assertTrue(service.nextVideo().getVideoUrl().endsWith("/a.mp4"));
        assertEquals(1, background.size());
        verify(http, times(1)).exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class));

        background.get(0).run();
        assertTrue(service.nextVideo().getVideoUrl().endsWith("/b.mp4"));
        verify(http, times(2)).exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class));

        // 刷新完成后再过期，还能再排一次（refreshing 标记已复位）
        ReflectionTestUtils.setField(service, "catalogLoadedAt", 0L);
        service.nextVideo();
        assertEquals(2, background.size());
    }

    @Test
    void failedBackgroundRefreshKeepsTheOldCatalogForAnotherPeriod() {
        RestTemplate http = mock(RestTemplate.class);
        when(http.exchange(any(URI.class), eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok(PAGE_A))
                .thenThrow(new org.springframework.web.client.ResourceAccessException("timeout"));
        List<Runnable> background = new ArrayList<>();
        FunVideoFeedService service = new FunVideoFeedService(http, background::add);
        ReflectionTestUtils.setField(service, "sourceUrl", "https://hefollo.com/?dir");
        ReflectionTestUtils.setField(service, "catalogCacheTtlSeconds", 1800L);

        service.nextVideo();
        ReflectionTestUtils.setField(service, "catalogLoadedAt", 0L);
        service.nextVideo();
        background.get(0).run();

        assertTrue(service.nextVideo().getVideoUrl().endsWith("/a.mp4"));
        long loadedAt = (Long) ReflectionTestUtils.getField(service, "catalogLoadedAt");
        assertTrue(loadedAt > 0, "失败后要续期，别让每个请求都去撞失败的上游");
        assertEquals(1, background.size());
    }
}
