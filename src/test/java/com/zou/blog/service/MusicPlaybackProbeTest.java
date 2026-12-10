package com.zou.blog.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** 按 2026-09-22 实测的网易云外链行为模拟：整首、404 页、30 秒试听、不支持 Range。 */
class MusicPlaybackProbeTest {

    private HttpServer server;
    private String base;
    private final AtomicReference<String> cookieSeen = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // 起风了 fee=8：外链 302 到音频，整首 5.2 MB
        redirect("/outer/full", "/audio/full");
        audio("/audio/full", 5_214_920L, true);
        // 老街 fee=1：不带 Cookie 被 302 到 /404 网页
        redirect("/outer/vip", "/redirect-again");
        redirect("/redirect-again", "/404");
        server.createContext("/404", ex -> {
            byte[] html = "<!DOCTYPE html><html>404</html>".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/html;charset=utf8");
            ex.sendResponseHeaders(200, html.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(html);
            }
        });
        // 带网易云 Cookie 时同一首歌给的 30 秒试听片段（481 KB）
        redirect("/outer/trial", "/audio/trial");
        audio("/audio/trial", 481_115L, true);
        // 不认 Range 的服务器：200 + 完整 Content-Length
        audio("/audio/no-range", 4_000_000L, false);
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void fullTrackBehindARedirectIsPlayable() {
        MusicPlaybackProbe.Result result = probe().probe(base + "/outer/full", 325);
        assertThat(result.isPlayable()).isTrue();
        assertThat(cookieSeen.get()).as("要像没登录网易云的访客一样请求").isNull();
    }

    @Test
    void vipSongThatLandsOnAWebPageIsRejected() {
        MusicPlaybackProbe.Result result = probe().probe(base + "/outer/vip", 318);
        assertThat(result.isPlayable()).isFalse();
        assertThat(result.getReason()).contains("版权受限");
    }

    @Test
    void thirtySecondTrialIsRejectedEvenThoughItIsAudio() {
        MusicPlaybackProbe.Result result = probe().probe(base + "/outer/trial", 318);
        assertThat(result.isPlayable()).isFalse();
        assertThat(result.getReason()).contains("试听片段").contains("30 秒");
    }

    @Test
    void serversThatIgnoreRangeAreJudgedByContentLength() {
        assertThat(probe().probe(base + "/audio/no-range", 300).isPlayable()).isTrue();
    }

    @Test
    void shortSongsAreNotMistakenForTrials() {
        // 本来就只有 40 秒的曲子，文件小是正常的
        assertThat(probe().probe(base + "/audio/trial", 40).isPlayable()).isTrue();
        // 时长未知时只要求是音频
        assertThat(probe().probe(base + "/audio/trial", 0).isPlayable()).isTrue();
    }

    @Test
    void unreachableOrEmptyAddressesAreNotPlayable() {
        assertThat(probe().probe("", 200).isPlayable()).isFalse();
        assertThat(probe().probe("http://127.0.0.1:1/x.mp3", 200).isPlayable()).isFalse();
    }

    private MusicPlaybackProbe probe() {
        return new MusicPlaybackProbe(2000);
    }

    private void redirect(String path, String target) {
        server.createContext(path, ex -> {
            if (ex.getRequestHeaders().getFirst("Cookie") != null) {
                cookieSeen.set(ex.getRequestHeaders().getFirst("Cookie"));
            }
            ex.getResponseHeaders().set("Location", target);
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
    }

    private void audio(String path, long total, boolean supportsRange) {
        server.createContext(path, ex -> {
            ex.getResponseHeaders().set("Content-Type", "audio/mpeg");
            boolean ranged = supportsRange && "bytes=0-0".equals(ex.getRequestHeaders().getFirst("Range"));
            if (ranged) {
                ex.getResponseHeaders().set("Content-Range", "bytes 0-0/" + total);
                ex.sendResponseHeaders(206, 1);
                try (OutputStream out = ex.getResponseBody()) {
                    out.write(0x49);
                }
            } else {
                // 只声明长度，写一点就断开，模拟客户端提前关闭
                ex.getResponseHeaders().set("Content-Length", String.valueOf(total));
                ex.sendResponseHeaders(200, total);
                try (OutputStream out = ex.getResponseBody()) {
                    out.write(new byte[16]);
                } catch (IOException ignored) {
                    // 客户端读完 1 个字节就走了
                }
            }
        });
    }
}
