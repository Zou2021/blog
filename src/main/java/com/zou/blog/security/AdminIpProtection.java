package com.zou.blog.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import javax.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

@Service
public class AdminIpProtection {
    private static final DefaultRedisScript<Long> RATE = new DefaultRedisScript<>(
            "local n=redis.call('incr',KEYS[1]); if n==1 then redis.call('expire',KEYS[1],60) end; return n",Long.class);
    private final StringRedisTemplate redis;
    private final AdminBanStore bans;
    private final Cache<String,Long> trafficBans = Caffeine.newBuilder().maximumSize(16384)
            .expireAfterWrite(24,TimeUnit.HOURS).build();

    public AdminIpProtection(StringRedisTemplate redis, AdminBanStore bans) {
        this.redis=redis;
        this.bans=bans;
    }
    public static String client(HttpServletRequest request) {
        String peer=request.getRemoteAddr();
        if ("127.0.0.1".equals(peer)||"::1".equals(peer)||"0:0:0:0:0:0:0:1".equals(peer)) {
            String supplied=request.getHeader("X-Real-IP");
            if (supplied!=null && supplied.length()<=45 && supplied.matches("[0-9A-Fa-f:.]+")) return supplied;
        }
        return peer;
    }
    public boolean failed(String ip) { return bans.failed(ip); }
    public boolean authenticated(String ip) { return bans.authenticated(ip); }
    public boolean loginLocked(String ip) { return bans.blockedFor(ip,true)>0; }
    public long check(String ip, boolean authenticated, boolean login) {
        Long cached = trafficBans.getIfPresent(ip);
        long now=System.currentTimeMillis();
        if (cached != null && cached > now) return (cached-now+999)/1000;
        long remaining=bans.blockedFor(ip,login);
        if (remaining>0) {
            if (!login) trafficBans.put(ip,now+remaining*1000);
            return remaining;
        }
        Long count=redis.execute(RATE,Collections.singletonList("blog:admin:rate:"+ip));
        if (count==null) throw new IllegalStateException("后台访问频率检查未完成");
        if (count <= (authenticated ? 360 : 120)) return 0;
        long seconds=bans.banTraffic(ip);
        trafficBans.put(ip,now+seconds*1000);
        return seconds;
    }
}
