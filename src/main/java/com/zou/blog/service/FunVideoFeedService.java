package com.zou.blog.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 Hefollo 文件目录读取留言板使用的竖屏 MP4，并向浏览器返回原始直链。
 */
@Slf4j
@Service
public class FunVideoFeedService {

    private static final String TRUSTED_VIDEO_HOST = "hefollo.com";
    private static final String VIDEO_DIRECTORY = "小姐姐竖屏视频";
    private static final String VIDEO_NICKNAME = "Hefollo";
    private static final String VIDEO_DESCRIPTION = "小姐姐竖屏视频";
    private static final String BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                    + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";
    private static final Pattern VIDEO_PATH_PATTERN = Pattern.compile(
            "\"url_path\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"",
            Pattern.CASE_INSENSITIVE);

    private final RestTemplate restTemplate;
    private final Executor refreshExecutor;
    private final Object refreshMonitor = new Object();
    private final AtomicInteger nextIndex = new AtomicInteger();
    private final AtomicBoolean refreshing = new AtomicBoolean();

    private volatile List<String> cachedVideoUrls = Collections.emptyList();
    private volatile long catalogLoadedAt;

    @Value("${fun-video.source-url:https://hefollo.com/?%E5%B0%8F%E5%A7%90%E5%A7%90%E7%AB%96%E5%B1%8F%E8%A7%86%E9%A2%91}")
    private String sourceUrl;

    @Value("${fun-video.catalog-cache-ttl-seconds:1800}")
    private long catalogCacheTtlSeconds;

    @Autowired
    public FunVideoFeedService(RestTemplate restTemplate) {
        this(restTemplate, Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "fun-video-catalog-refresh");
            thread.setDaemon(true);
            return thread;
        }));
    }

    FunVideoFeedService(RestTemplate restTemplate, Executor refreshExecutor) {
        this.restTemplate = restTemplate;
        this.refreshExecutor = refreshExecutor;
    }

    public PreparedVideo nextVideo() {
        List<String> videoUrls = currentVideoUrls();
        int index = Math.floorMod(nextIndex.getAndIncrement(), videoUrls.size());
        return new PreparedVideo(
                VIDEO_NICKNAME,
                VIDEO_DESCRIPTION,
                videoUrls.get(index)
        );
    }

    /**
     * 目录过期时先把旧目录给出去，后台换新：拉一次 Hefollo 要 3~6 秒，以前谁碰上过期谁就同步等
     * （2026-09-20~24 日志 /api/fun/video p95 3 秒、最长 6.5 秒），其他并发请求还一起卡在锁上。
     * 只有进程起来后的第一次没有旧目录可给，仍同步拉。
     */
    private List<String> currentVideoUrls() {
        List<String> current = cachedVideoUrls;
        if (!current.isEmpty()) {
            if (isCatalogExpired()) {
                refreshInBackground();
            }
            return current;
        }

        synchronized (refreshMonitor) {
            current = cachedVideoUrls;
            if (!current.isEmpty()) {
                return current;
            }
            return refreshCatalog();
        }
    }

    private void refreshInBackground() {
        if (!refreshing.compareAndSet(false, true)) {
            return;
        }
        try {
            refreshExecutor.execute(() -> {
                try {
                    synchronized (refreshMonitor) {
                        if (isCatalogExpired()) {
                            refreshCatalog();
                        }
                    }
                } catch (VideoFeedException ex) {
                    // refreshCatalog 已续期旧目录并记了 WARN
                } finally {
                    refreshing.set(false);
                }
            });
        } catch (RuntimeException ex) {
            refreshing.set(false);
            throw ex;
        }
    }

    /** 调用方持有 refreshMonitor。拉取失败时沿用旧目录并续一个周期，避免每个请求都去撞失败的上游。 */
    private List<String> refreshCatalog() {
        List<String> current = cachedVideoUrls;
        try {
            List<String> refreshed = fetchVideoUrls();
            cachedVideoUrls = refreshed;
            catalogLoadedAt = System.currentTimeMillis();
            nextIndex.set(0);
            log.info("已从 Hefollo 刷新留言板视频目录，共 {} 条 MP4", refreshed.size());
            return refreshed;
        } catch (VideoFeedException ex) {
            if (!current.isEmpty()) {
                log.warn("Hefollo 视频目录刷新失败，继续使用上次目录: {}", ex.getMessage());
                catalogLoadedAt = System.currentTimeMillis();
                return current;
            }
            throw ex;
        }
    }

    private boolean isCatalogExpired() {
        long ttlMillis = TimeUnit.SECONDS.toMillis(Math.max(0, catalogCacheTtlSeconds));
        return ttlMillis == 0 || System.currentTimeMillis() - catalogLoadedAt >= ttlMillis;
    }

    private List<String> fetchVideoUrls() {
        HttpHeaders headers = new HttpHeaders();
        headers.setAccept(Collections.singletonList(MediaType.TEXT_HTML));
        headers.set(HttpHeaders.USER_AGENT, BROWSER_USER_AGENT);

        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    URI.create(sourceUrl),
                    HttpMethod.GET,
                    new HttpEntity<>(headers),
                    String.class
            );
            if (!response.getStatusCode().is2xxSuccessful() || !hasText(response.getBody())) {
                throw new VideoFeedException("视频目录暂时不可用");
            }

            List<String> videoUrls = parseVideoUrls(response.getBody());
            if (videoUrls.isEmpty()) {
                throw new VideoFeedException("视频目录中没有可用的 MP4");
            }
            Collections.shuffle(videoUrls);
            return Collections.unmodifiableList(videoUrls);
        } catch (RestClientException ex) {
            throw new VideoFeedException("视频目录暂时不可用", ex);
        }
    }

    private List<String> parseVideoUrls(String page) {
        Set<String> uniqueUrls = new LinkedHashSet<>();
        Matcher matcher = VIDEO_PATH_PATTERN.matcher(page);
        while (matcher.find()) {
            String videoUrl = toTrustedVideoUrl(matcher.group(1));
            if (videoUrl != null) {
                uniqueUrls.add(videoUrl);
            }
        }
        return new ArrayList<>(uniqueUrls);
    }

    private String toTrustedVideoUrl(String rawPath) {
        if (!hasText(rawPath)) {
            return null;
        }

        String path = rawPath.trim().replace("\\/", "/");
        String expectedPrefix = VIDEO_DIRECTORY + "/";
        if (path.startsWith("/")) {
            path = path.substring(1);
        }
        if (!path.startsWith(expectedPrefix)
                || path.substring(expectedPrefix.length()).contains("/")
                || !path.toLowerCase(Locale.ROOT).endsWith(".mp4")) {
            return null;
        }

        return UriComponentsBuilder.newInstance()
                .scheme("https")
                .host(TRUSTED_VIDEO_HOST)
                .path("/")
                .path(path)
                .build()
                .encode()
                .toUriString();
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    public static class PreparedVideo {
        private final String nickname;
        private final String description;
        private final String videoUrl;

        public PreparedVideo(String nickname, String description, String videoUrl) {
            this.nickname = nickname;
            this.description = description;
            this.videoUrl = videoUrl;
        }

        public String getNickname() {
            return nickname;
        }

        public String getDescription() {
            return description;
        }

        public String getVideoUrl() {
            return videoUrl;
        }
    }

    public static class VideoFeedException extends RuntimeException {
        public VideoFeedException(String message) {
            super(message);
        }

        public VideoFeedException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
