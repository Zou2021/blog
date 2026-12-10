package com.zou.blog.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 判断一个音频地址对<b>普通访客</b>能不能完整播放。
 *
 * <p>网易云外链的返回取决于请求方：不带网易云 Cookie 的访客，VIP 歌曲（详情 fee=1）会被 302 到 404 页；
 * 浏览器里登录过网易云的人却能拿到 30 秒试听片段（2026-09-22 实测老街：无 Cookie → HTML，带匿名 Cookie →
 * 481 KB mp3）。博主自己的浏览器恰好是后一种，于是「后台试听能响、访客点了没声音」。
 * 详情里的 fee 也靠不住：起风了 fee=8（标准音质免费）外链照样给整首。</p>
 *
 * <p>所以这里不看 fee，直接像访客一样去取：不带 Cookie、自己跟随跳转、只要 1 个字节并从 Content-Range 读出总大小，
 * 最终必须是音频，且大小对得上歌曲时长（按 64 kbps 下限算，30 秒试听按 128 kbps 约 480 KB，远达不到）。</p>
 */
@Component
public class MusicPlaybackProbe {

    private static final Logger log = LoggerFactory.getLogger(MusicPlaybackProbe.class);

    static final String BROWSER_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";
    /** 64 kbps：比网易云最低的标准音质还低，完整歌曲不会小于它。 */
    static final int MIN_BYTES_PER_SECOND = 8_000;
    /** 太短的歌本身就可能只有几十秒，不拿大小去卡。 */
    static final int SIZE_CHECK_MIN_DURATION = 45;
    private static final int MAX_REDIRECTS = 5;
    private static final Pattern CONTENT_RANGE_TOTAL = Pattern.compile("/(\\d+)\\s*$");

    private final int timeoutMillis;

    public MusicPlaybackProbe() {
        this(5000);
    }

    MusicPlaybackProbe(int timeoutMillis) {
        this.timeoutMillis = timeoutMillis;
    }

    public Result probe(String audioUrl, Integer durationSeconds) {
        if (audioUrl == null || audioUrl.trim().isEmpty()) {
            return Result.unplayable("没有音频地址");
        }
        String current = audioUrl.trim();
        try {
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                HttpURLConnection connection = (HttpURLConnection) new URL(current).openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(timeoutMillis);
                connection.setReadTimeout(timeoutMillis);
                connection.setRequestProperty("User-Agent", BROWSER_UA);
                connection.setRequestProperty("Range", "bytes=0-0");
                try {
                    int status = connection.getResponseCode();
                    if (status >= 300 && status < 400) {
                        String location = connection.getHeaderField("Location");
                        if (location == null || location.isEmpty()) {
                            return Result.unplayable("跳转缺少目标地址");
                        }
                        current = new URL(new URL(current), location).toString();
                        continue;
                    }
                    if (status != 200 && status != 206) {
                        return Result.unplayable("音频地址返回 HTTP " + status);
                    }
                    String type = connection.getContentType();
                    if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("audio/")) {
                        // 网易云受限歌曲最终落在 music.163.com/404，返回的是网页
                        return Result.unplayable("取到的不是音频（版权受限，访客无法播放）");
                    }
                    long total = totalBytes(connection, status);
                    if (durationSeconds != null && durationSeconds >= SIZE_CHECK_MIN_DURATION && total > 0
                            && total < (long) durationSeconds * MIN_BYTES_PER_SECOND) {
                        return Result.unplayable("只能取到约 " + Math.max(1, total * 8 / 128_000)
                                + " 秒的试听片段，不是完整歌曲");
                    }
                    return Result.playable();
                } finally {
                    drain(connection);
                    connection.disconnect();
                }
            }
            return Result.unplayable("跳转次数过多");
        } catch (IOException | RuntimeException e) {
            log.debug("音频可播性探测失败：{}", audioUrl, e);
            return Result.unplayable("音频地址访问失败，稍后再试");
        }
    }

    private static long totalBytes(HttpURLConnection connection, int status) {
        if (status == 206) {
            String range = connection.getHeaderField("Content-Range");
            if (range != null) {
                Matcher matcher = CONTENT_RANGE_TOTAL.matcher(range);
                if (matcher.find()) {
                    return Long.parseLong(matcher.group(1));
                }
            }
            return -1;
        }
        return connection.getContentLengthLong();
    }

    private static void drain(HttpURLConnection connection) {
        try (InputStream in = connection.getErrorStream() != null
                ? connection.getErrorStream() : connection.getInputStream()) {
            if (in != null) {
                byte[] buffer = new byte[512];
                int budget = 4096;
                int n;
                while (budget > 0 && (n = in.read(buffer)) != -1) {
                    budget -= n;
                }
            }
        } catch (IOException ignored) {
            // 只为及时释放连接
        }
    }

    public static final class Result {
        private final boolean playable;
        private final String reason;

        private Result(boolean playable, String reason) {
            this.playable = playable;
            this.reason = reason;
        }

        static Result playable() {
            return new Result(true, null);
        }

        static Result unplayable(String reason) {
            return new Result(false, reason);
        }

        public boolean isPlayable() {
            return playable;
        }

        /** 不能播放的原因，可直接展示。 */
        public String getReason() {
            return reason;
        }
    }
}
