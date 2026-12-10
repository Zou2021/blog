package com.zou.blog.service;

import com.alibaba.fastjson.JSON;
import com.zou.blog.util.DogetuStickerUrl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads the public Dogetu sticker catalogue through a bounded, cached
 * server-side metadata adapter. Images are still delivered directly by
 * Dogetu; this service only parses catalogue HTML into safe image URLs.
 */
@Slf4j
@Service
public class DoutuStickerService {

    private static final String DOGE_BASE_URL = "https://www.dogetu.com";
    private static final String LATEST_PATH = "/biaoqing.html";
    private static final String SEARCH_PATH = "/search.html";
    private static final int MAX_PAGE = 500;
    private static final int MAX_KEYWORD_CODE_POINTS = 30;
    private static final int MAX_ITEMS = 50;
    private static final int MAX_CACHE_ENTRIES = 240;
    private static final long LATEST_TTL_MILLIS = 10L * 60L * 1000L;
    private static final long SEARCH_TTL_MILLIS = 20L * 60L * 1000L;
    private static final long STALE_TTL_MILLIS = 6L * 60L * 60L * 1000L;
    private static final Pattern PAGE_QUERY_PATTERN = Pattern.compile(
            "(?:^|[?&])page=(\\d+)(?:&|$)");

    /** 上游整站故障时（2026-09-25 dogetu 所有页面 500，图片仍可访问），这段时间内不再发请求，直接走快照/兜底。 */
    private static final long OUTAGE_BACKOFF_MILLIS = 60L * 1000L;
    private static final String FALLBACK_RESOURCE = "/stickers/fallback.json";

    private final PageFetcher pageFetcher;
    private final Clock clock;
    /** 最近一次成功拉到的「最新」第一页，落盘后重启也在；null 表示不落盘（测试）。 */
    private final Path snapshotFile;
    private volatile long upstreamDownUntil;
    private volatile List<StickerItem> fallbackItems;
    private final Map<String, CacheEntry> cache =
            new LinkedHashMap<String, CacheEntry>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CacheEntry> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            };

    @Autowired
    public DoutuStickerService(
            @Value("${blog.stickers.snapshot-file:${java.io.tmpdir}/blog-sticker-latest.json}") String snapshotFile) {
        this(new HttpPageFetcher(), Clock.systemUTC(),
                snapshotFile == null || snapshotFile.trim().isEmpty() ? null : Paths.get(snapshotFile.trim()));
    }

    DoutuStickerService(PageFetcher pageFetcher, Clock clock) {
        this(pageFetcher, clock, null);
    }

    DoutuStickerService(PageFetcher pageFetcher, Clock clock, Path snapshotFile) {
        this.pageFetcher = pageFetcher;
        this.clock = clock;
        this.snapshotFile = snapshotFile;
    }

    public StickerPage getStickers(String keyword, int page) {
        String normalizedKeyword = normalizeKeyword(keyword);
        validatePage(page);
        String cacheKey = normalizedKeyword + ":" + page;
        long now = clock.millis();
        CacheEntry cached = getCached(cacheKey);
        long freshTtl = normalizedKeyword.isEmpty()
                ? LATEST_TTL_MILLIS
                : SEARCH_TTL_MILLIS;
        if (cached != null && now - cached.loadedAt <= freshTtl) {
            return cached.page.withStale(false);
        }

        if (now < upstreamDownUntil) {
            // 故障窗口内不打上游，也不延长窗口
            return degraded(cached, now, normalizedKeyword, page,
                    new IOException("Dogetu is in an outage backoff window"));
        }
        try {
            String sourceUrl = buildSourceUrl(normalizedKeyword, page);
            StickerPage loaded = parsePage(
                    pageFetcher.fetch(sourceUrl),
                    normalizedKeyword,
                    page);
            if (normalizedKeyword.isEmpty() && loaded.getItems().isEmpty()) {
                throw new IOException("Dogetu returned an empty latest catalogue");
            }
            putCached(cacheKey, new CacheEntry(loaded, now));
            if (normalizedKeyword.isEmpty() && page == 1) {
                saveSnapshot(loaded);
            }
            return loaded.withStale(false);
        } catch (IOException | RuntimeException exception) {
            markUpstreamDown(now, exception);
            return degraded(cached, now, normalizedKeyword, page, exception);
        }
    }

    /** 上游拿不到时的降级顺序：内存里没过期太久的旧页 → 落盘快照 → 随包分发的站内表情包；搜索没有降级。 */
    private StickerPage degraded(CacheEntry cached, long now, String normalizedKeyword, int page, Exception cause) {
        if (cached != null && now - cached.loadedAt <= STALE_TTL_MILLIS) {
            return cached.page.withStale(true);
        }
        if (normalizedKeyword.isEmpty()) {
            StickerPage snapshot = loadSnapshot(page);
            if (snapshot != null) {
                return snapshot;
            }
            StickerPage fallback = fallbackPage(page);
            if (fallback != null) {
                return fallback;
            }
        }
        throw new StickerFeedUnavailableException(
                normalizedKeyword.isEmpty()
                        ? "表情包暂时加载失败，请稍后重试"
                        : "表情包站点暂时故障，搜索不可用；「最新」里是最近用过的表情包",
                cause);
    }

    private void markUpstreamDown(long now, Exception exception) {
        if (now >= upstreamDownUntil) {
            log.warn("表情包上游不可用，{} 秒内不再请求: {}", OUTAGE_BACKOFF_MILLIS / 1000,
                    exception.getMessage());
        }
        upstreamDownUntil = now + OUTAGE_BACKOFF_MILLIS;
    }

    private void saveSnapshot(StickerPage page) {
        if (snapshotFile == null) {
            return;
        }
        try {
            List<String> urls = new ArrayList<>();
            for (StickerItem item : page.getItems()) {
                urls.add(item.getUrl());
            }
            Files.write(snapshotFile, JSON.toJSONString(urls).getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException exception) {
            log.debug("表情包目录快照写入失败: {}", exception.getMessage());
        }
    }

    private StickerPage loadSnapshot(int page) {
        if (snapshotFile == null || !Files.isRegularFile(snapshotFile)) {
            return null;
        }
        try {
            List<String> urls = JSON.parseArray(
                    new String(Files.readAllBytes(snapshotFile), StandardCharsets.UTF_8), String.class);
            return slice(toItems(urls), page);
        } catch (IOException | RuntimeException exception) {
            log.debug("表情包目录快照读取失败: {}", exception.getMessage());
            return null;
        }
    }

    /** 站内评论里用过的表情包（随包分发），上游故障、又没有快照时兜底。 */
    private StickerPage fallbackPage(int page) {
        List<StickerItem> items = fallbackItems;
        if (items == null) {
            try (InputStream input = DoutuStickerService.class.getResourceAsStream(FALLBACK_RESOURCE)) {
                if (input == null) {
                    return null;
                }
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[4096];
                int read;
                while ((read = input.read(chunk)) != -1) {
                    buffer.write(chunk, 0, read);
                }
                items = toItems(JSON.parseArray(
                        new String(buffer.toByteArray(), StandardCharsets.UTF_8), String.class));
                fallbackItems = items;
            } catch (IOException | RuntimeException exception) {
                log.debug("表情包兜底目录读取失败: {}", exception.getMessage());
                return null;
            }
        }
        return slice(items, page);
    }

    private static List<StickerItem> toItems(List<String> urls) {
        List<StickerItem> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (urls != null) {
            for (String candidate : urls) {
                String url = canonicalStickerUrl(candidate);
                if (url != null && seen.add(url)) {
                    items.add(new StickerItem(url, "表情包"));
                }
            }
        }
        return items;
    }

    private static StickerPage slice(List<StickerItem> items, int page) {
        int from = (page - 1) * MAX_ITEMS;
        if (items.isEmpty() || from >= items.size()) {
            return null;
        }
        int to = Math.min(items.size(), from + MAX_ITEMS);
        return new StickerPage(
                Collections.unmodifiableList(new ArrayList<>(items.subList(from, to))),
                "", page, to < items.size(), true);
    }

    static String buildSourceUrl(String keyword, int page) {
        String normalizedKeyword = normalizeKeyword(keyword);
        validatePage(page);
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(
                DOGE_BASE_URL + (normalizedKeyword.isEmpty() ? LATEST_PATH : SEARCH_PATH));
        if (!normalizedKeyword.isEmpty()) {
            builder.queryParam("keyword", normalizedKeyword);
        }
        if (page > 1) {
            builder.queryParam("page", page);
        }
        return builder.build().encode(StandardCharsets.UTF_8).toUriString();
    }

    static StickerPage parsePage(String html, String keyword, int page) {
        Document document = Jsoup.parse(html, DOGE_BASE_URL);
        Elements resultElements = document.select(
                ".pic-list .item .item-pic img[src]");
        List<StickerItem> items = new ArrayList<>();
        Set<String> seenUrls = new LinkedHashSet<>();
        for (Element image : resultElements) {
            if (items.size() >= MAX_ITEMS) {
                break;
            }
            String imageUrl = canonicalStickerUrl(image.attr("src"));
            if (imageUrl == null || !seenUrls.add(imageUrl)) {
                continue;
            }
            Element item = image.closest(".item");
            String title = "";
            if (item != null) {
                Element titleElement = item.selectFirst(".item-title");
                if (titleElement != null) {
                    title = firstNonBlank(
                            titleElement.attr("title"),
                            titleElement.text());
                }
            }
            title = firstNonBlank(
                    title,
                    image.attr("title"),
                    image.attr("alt"),
                    "表情包");
            items.add(new StickerItem(imageUrl, truncate(title.trim(), 80)));
        }

        if (items.isEmpty() && document.selectFirst(".pic-list .item") != null) {
            throw new IllegalStateException("Dogetu catalogue contains items but no supported image URLs");
        }

        boolean hasNext = false;
        for (Element link : document.select(".pagination a[href]")) {
            Matcher matcher = PAGE_QUERY_PATTERN.matcher(link.attr("href"));
            if (matcher.find()) {
                try {
                    if (Integer.parseInt(matcher.group(1)) == page + 1) {
                        hasNext = true;
                        break;
                    }
                } catch (NumberFormatException ignored) {
                    // Ignore malformed upstream pagination instead of failing
                    // the complete, otherwise valid sticker response.
                }
            }
        }
        return new StickerPage(
                Collections.unmodifiableList(items),
                keyword,
                page,
                hasNext,
                false);
    }

    static String canonicalStickerUrl(String candidate) {
        if (candidate == null || candidate.trim().isEmpty()) {
            return null;
        }
        try {
            return DogetuStickerUrl.canonical(URI.create(DOGE_BASE_URL).resolve(candidate.trim()).toString());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    static String normalizeKeyword(String keyword) {
        if (keyword == null) {
            return "";
        }
        String normalized = keyword.trim().replaceAll("\\s+", " ");
        if (normalized.codePointCount(0, normalized.length())
                > MAX_KEYWORD_CODE_POINTS) {
            throw new IllegalArgumentException("搜索关键词最多30个字");
        }
        return normalized;
    }

    private static void validatePage(int page) {
        if (page < 1 || page > MAX_PAGE) {
            throw new IllegalArgumentException("页码必须在1到500之间");
        }
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private static String truncate(String value, int maxCodePoints) {
        if (value.codePointCount(0, value.length()) <= maxCodePoints) {
            return value;
        }
        int end = value.offsetByCodePoints(0, maxCodePoints);
        return value.substring(0, end);
    }

    private synchronized CacheEntry getCached(String key) {
        return cache.get(key);
    }

    private synchronized void putCached(String key, CacheEntry entry) {
        cache.put(key, entry);
    }

    interface PageFetcher {
        String fetch(String sourceUrl) throws IOException;
    }

    private static final class HttpPageFetcher implements PageFetcher {

        private static final int MAX_HTML_BYTES = 1024 * 1024;

        @Override
        public String fetch(String sourceUrl) throws IOException {
            HttpURLConnection connection =
                    (HttpURLConnection) new URL(sourceUrl).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(3500);
            connection.setReadTimeout(8000);
            connection.setRequestMethod("GET");
            connection.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (compatible; mayday-blog/1.0)");
            connection.setRequestProperty(
                    "Accept",
                    "text/html,application/xhtml+xml");
            try {
                int status = connection.getResponseCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IOException("Unexpected Dogetu status: " + status);
                }
                int declaredLength = connection.getContentLength();
                if (declaredLength > MAX_HTML_BYTES) {
                    throw new IOException("Dogetu response is too large");
                }
                try (InputStream inputStream = connection.getInputStream();
                     ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int total = 0;
                    int read;
                    while ((read = inputStream.read(buffer)) != -1) {
                        total += read;
                        if (total > MAX_HTML_BYTES) {
                            throw new IOException("Dogetu response is too large");
                        }
                        outputStream.write(buffer, 0, read);
                    }
                    return new String(
                            outputStream.toByteArray(),
                            StandardCharsets.UTF_8);
                }
            } finally {
                connection.disconnect();
            }
        }
    }

    private static final class CacheEntry {
        private final StickerPage page;
        private final long loadedAt;

        private CacheEntry(StickerPage page, long loadedAt) {
            this.page = page;
            this.loadedAt = loadedAt;
        }
    }

    public static final class StickerPage {
        private final List<StickerItem> items;
        private final String keyword;
        private final int page;
        private final boolean hasNext;
        private final boolean stale;

        private StickerPage(List<StickerItem> items,
                            String keyword,
                            int page,
                            boolean hasNext,
                            boolean stale) {
            this.items = items;
            this.keyword = keyword;
            this.page = page;
            this.hasNext = hasNext;
            this.stale = stale;
        }

        private StickerPage withStale(boolean stale) {
            return new StickerPage(items, keyword, page, hasNext, stale);
        }

        public List<StickerItem> getItems() {
            return items;
        }

        public String getKeyword() {
            return keyword;
        }

        public int getPage() {
            return page;
        }

        public boolean isHasNext() {
            return hasNext;
        }

        public boolean isStale() {
            return stale;
        }
    }

    public static final class StickerItem {
        private final String url;
        private final String title;

        private StickerItem(String url, String title) {
            this.url = url;
            this.title = title;
        }

        public String getUrl() {
            return url;
        }

        public String getTitle() {
            return title;
        }
    }

    public static final class StickerFeedUnavailableException
            extends RuntimeException {
        public StickerFeedUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
