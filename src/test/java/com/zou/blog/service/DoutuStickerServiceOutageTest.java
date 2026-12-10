package com.zou.blog.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 2026-09-25 dogetu 整站返回 500（图片仍能访问），/api/stickers 跟着 502、每次还要等 2.8 秒。
 * 上游挂了要：60 秒内不再请求；先给最近一次成功的目录（落盘，重启不丢）；再没有就给站内用过的表情包。
 */
class DoutuStickerServiceOutageTest {

    private static String rep(char c) {
        return new String(new char[32]).replace('\0', c);
    }

    private static final String PAGE_HTML = "<div class='pic-list'>"
            + "<div class='item'><div class='item-pic'><img src='/dogetu/images/emo_d/" + rep('a') + ".jpg' alt='哈哈'></div></div>"
            + "<div class='item'><div class='item-pic'><img src='/data/doutula/" + rep('b') + ".gif' alt='嘿嘿'></div></div>"
            + "</div><div class='pagination'><a href='/biaoqing.html?page=2'>2</a></div>";
    private static final String IMAGE_BASE = "https://www.dogetu.com/dogetu/images/emo_d/";

    @Test
    void bundledFallbackServesTheLatestTabWhenUpstreamIsDownAndNothingIsCached() {
        AtomicInteger calls = new AtomicInteger();
        DoutuStickerService service = new DoutuStickerService(url -> {
            calls.incrementAndGet();
            throw new IOException("Unexpected Dogetu status: 500");
        }, Clock.systemUTC(), null);

        DoutuStickerService.StickerPage first = service.getStickers("", 1);
        assertThat(first.isStale()).isTrue();
        assertThat(first.getItems()).hasSize(50);
        assertThat(first.isHasNext()).isTrue();
        assertThat(first.getItems().get(0).getUrl()).startsWith(IMAGE_BASE);

        DoutuStickerService.StickerPage second = service.getStickers("", 2);
        assertThat(second.getItems()).hasSize(16);
        assertThat(second.isHasNext()).isFalse();

        // 故障窗口内不再打上游：三次调用只发了一次请求（第二次调用已在窗口内）
        assertThat(calls.get()).isEqualTo(1);
        assertThatThrownBy(() -> service.getStickers("哈哈", 1))
                .isInstanceOf(DoutuStickerService.StickerFeedUnavailableException.class)
                .hasMessageContaining("搜索不可用");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void lastGoodCatalogueIsWrittenToDiskAndSurvivesARestart(@TempDir Path dir) {
        Path snapshot = dir.resolve("stickers.json");
        DoutuStickerService healthy = new DoutuStickerService(url -> PAGE_HTML, Clock.systemUTC(), snapshot);
        DoutuStickerService.StickerPage live = healthy.getStickers("", 1);
        assertThat(live.isStale()).isFalse();
        assertThat(live.getItems()).hasSize(2);
        assertThat(snapshot).exists();

        // “重启”后上游已挂：新实例没有内存缓存，从快照恢复，而不是兜底列表
        DoutuStickerService restarted = new DoutuStickerService(url -> {
            throw new IOException("Unexpected Dogetu status: 500");
        }, Clock.systemUTC(), snapshot);
        DoutuStickerService.StickerPage recovered = restarted.getStickers("", 1);
        assertThat(recovered.isStale()).isTrue();
        assertThat(recovered.getItems()).extracting(DoutuStickerService.StickerItem::getUrl)
                .containsExactly(IMAGE_BASE + rep('a') + ".jpg", IMAGE_BASE + rep('b') + ".gif");
    }

    @Test
    void coldStartAcceptsOldSnapshotAndDeduplicatesBothImagePaths(@TempDir Path dir) throws IOException {
        Path snapshot = dir.resolve("stickers.json");
        String file = rep('a') + ".png";
        String stored = "[\"https://www.dogetu.com/data/doutula/" + file + "\",\"" + IMAGE_BASE + file + "\"]";
        Files.write(snapshot, stored.getBytes(StandardCharsets.UTF_8));
        DoutuStickerService service = new DoutuStickerService(url -> {
            throw new IOException("upstream down");
        }, Clock.systemUTC(), snapshot);
        assertThat(service.getStickers("", 1).getItems()).extracting(DoutuStickerService.StickerItem::getUrl)
                .containsExactly(IMAGE_BASE + file);
    }

    @Test
    void latestAndSearchPagesRecognizeCurrentImagesAndCacheTheResult() {
        AtomicInteger calls = new AtomicInteger();
        DoutuStickerService service = new DoutuStickerService(url -> {
            calls.incrementAndGet();
            return PAGE_HTML;
        }, Clock.systemUTC());
        for (String keyword : new String[] {"", "开心"}) {
            DoutuStickerService.StickerPage first = service.getStickers(keyword, 1);
            assertThat(first.isStale()).isFalse();
            assertThat(first.isHasNext()).isTrue();
            assertThat(first.getItems()).extracting(DoutuStickerService.StickerItem::getUrl)
                    .containsExactly(IMAGE_BASE + rep('a') + ".jpg", IMAGE_BASE + rep('b') + ".gif");
            assertThat(service.getStickers(keyword, 2).getPage()).isEqualTo(2);
            assertThat(service.getStickers(keyword, 1).getItems().get(0).getTitle()).isEqualTo("哈哈");
        }
        assertThat(calls.get()).isEqualTo(4);
    }

    @Test
    void unreadableSearchImagesAreNotCachedAsGenuineZeroMatches() {
        String broken = PAGE_HTML.replace("/dogetu/images/emo_d/", "https://elsewhere.example/")
                .replace("/data/doutula/", "/unknown/");
        long[] now = {0L};
        AtomicInteger calls = new AtomicInteger();
        DoutuStickerService service = new DoutuStickerService(
                url -> calls.incrementAndGet() == 1 ? broken : PAGE_HTML, clockAt(now));
        assertThatThrownBy(() -> service.getStickers("开心", 1))
                .isInstanceOf(DoutuStickerService.StickerFeedUnavailableException.class);
        now[0] = 61_000L;
        assertThat(service.getStickers("开心", 1).getItems()).hasSize(2);
        assertThat(service.getStickers(" 开心 ", 1).getItems()).hasSize(2);
        assertThat(calls.get()).isEqualTo(2);
        DoutuStickerService empty = new DoutuStickerService(url -> "<div class='pic-list'></div>", Clock.systemUTC());
        assertThat(empty.getStickers("无匹配", 1).getItems()).isEmpty();
    }

    @Test
    void currentImagePathDoesNotRelaxTrustedOriginAndFilenameRestrictions() {
        String url = IMAGE_BASE + rep('a') + ".gif";
        for (String invalid : new String[]{url.replace("https:", "http:"), url.replace(".com/", ".com.evil/"),
                url.replace(".com/", ".com:9443/"), url.replace(".com/", ".com@elsewhere.example/"),
                url + "?x=1", url + "#fragment", url.replace(".gif", ".svg"), url.replace(rep('a'), "short")}) {
            assertThat(DoutuStickerService.canonicalStickerUrl(invalid)).as(invalid).isNull();
        }
    }

    @Test
    void backoffWindowExpiresAndUpstreamIsTriedAgain() {
        AtomicInteger calls = new AtomicInteger();
        long[] now = {0L};
        DoutuStickerService service = new DoutuStickerService(url -> {
            if (calls.incrementAndGet() == 1) {
                throw new IOException("Unexpected Dogetu status: 500");
            }
            return PAGE_HTML;
        }, clockAt(now), null);

        assertThat(service.getStickers("", 1).isStale()).isTrue();
        now[0] = 30_000L;
        assertThat(service.getStickers("", 1).isStale()).isTrue();
        assertThat(calls.get()).isEqualTo(1);
        now[0] = 61_000L;
        assertThat(service.getStickers("", 1).isStale()).isFalse();
        assertThat(calls.get()).isEqualTo(2);
    }

    private static Clock clockAt(long[] now) {
        return new Clock() {
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return Instant.ofEpochMilli(now[0]); }
        };
    }
}
