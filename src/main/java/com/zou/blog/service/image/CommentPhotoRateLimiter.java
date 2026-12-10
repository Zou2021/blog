package com.zou.blog.service.image;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 访客传图的频率上限：单个访客 10 分钟 12 张，全站 1 小时 200 张。
 *
 * <p>留言是匿名的，没有登录可依托；单人上限挡住手滑连点和脚本刷，全站上限兜住存储与流量。
 * 只在内存里计数，重启清零——这里要的是挡刷，不是精确计费。</p>
 */
@Component
public class CommentPhotoRateLimiter {

    static final int PER_CLIENT = 12;
    static final Duration CLIENT_WINDOW = Duration.ofMinutes(10);
    static final int GLOBAL = 200;
    static final Duration GLOBAL_WINDOW = Duration.ofHours(1);
    /** 记住的访客数超过这个值就整体清理一次过期记录，防止被大量 IP 撑爆内存 */
    private static final int MAX_TRACKED_CLIENTS = 5000;

    private final Clock clock;
    private final Map<String, Deque<Long>> clients = new HashMap<>();
    private final Deque<Long> global = new ArrayDeque<>();

    @Autowired
    public CommentPhotoRateLimiter() {
        this(Clock.systemUTC());
    }

    CommentPhotoRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** 放行则记一次；超限抛 {@link RateLimitedException}，不计数。 */
    public synchronized void acquire(String client) {
        long now = clock.millis();
        prune(global, now - GLOBAL_WINDOW.toMillis());
        if (global.size() >= GLOBAL) {
            throw new RateLimitedException("这会儿上传图片的人有点多，请过一会儿再试");
        }
        String key = client == null || client.isEmpty() ? "unknown" : client;
        Deque<Long> mine = clients.get(key);
        if (mine != null) {
            prune(mine, now - CLIENT_WINDOW.toMillis());
        }
        if (mine != null && mine.size() >= PER_CLIENT) {
            throw new RateLimitedException("上传太频繁了，请过几分钟再试");
        }
        if (mine == null) {
            if (clients.size() >= MAX_TRACKED_CLIENTS) {
                evictIdle(now);
            }
            mine = new ArrayDeque<>();
            clients.put(key, mine);
        }
        mine.addLast(now);
        global.addLast(now);
    }

    private void evictIdle(long now) {
        Iterator<Deque<Long>> it = clients.values().iterator();
        while (it.hasNext()) {
            Deque<Long> times = it.next();
            prune(times, now - CLIENT_WINDOW.toMillis());
            if (times.isEmpty()) {
                it.remove();
            }
        }
    }

    private static void prune(Deque<Long> times, long before) {
        while (!times.isEmpty() && times.peekFirst() <= before) {
            times.pollFirst();
        }
    }

    public static final class RateLimitedException extends ImageUploadException {
        public RateLimitedException(String message) {
            super(message);
        }
    }
}
