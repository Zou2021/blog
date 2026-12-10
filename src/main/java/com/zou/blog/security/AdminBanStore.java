package com.zou.blog.security;

import com.zou.blog.config.QiniuCoverProperties;
import com.zou.blog.email.EmailNotificationService;
import com.zou.blog.model.enums.EmailNotificationType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** One durable row per offending IP. Only transitions (not ordinary requests) write to MySQL. */
@Service
public class AdminBanStore {
    static final long DAY = TimeUnit.DAYS.toMillis(1);
    private final JdbcTemplate db;
    private final EmailNotificationService mail;
    private final QiniuCoverProperties site;

    public AdminBanStore(JdbcTemplate db, EmailNotificationService mail, QiniuCoverProperties site) {
        this.db = db;
        this.mail = mail;
        this.site = site;
    }

    public long blockedFor(String ip, boolean login) {
        String sql = login ? "SELECT GREATEST(login_until,traffic_until) FROM blog_admin_ip_guard WHERE ip=?" :
                "SELECT traffic_until FROM blog_admin_ip_guard WHERE ip=?";
        List<Long> expiry = db.queryForList(sql, Long.class, ip);
        return expiry.isEmpty() ? 0 : secondsLeft(expiry.get(0));
    }

    private long secondsLeft(long until) {
        return Math.max(0, (until - System.currentTimeMillis() + 999) / 1000);
    }

    private void ensureRow(String ip) {
        db.update("INSERT INTO blog_admin_ip_guard(ip) VALUES (?) ON DUPLICATE KEY UPDATE ip=VALUES(ip)", ip);
    }

    @Transactional
    public boolean failed(String ip) {
        ensureRow(ip);
        long now = System.currentTimeMillis();
        long[] row = db.queryForObject("SELECT failures,failure_at,login_until FROM blog_admin_ip_guard WHERE ip=? FOR UPDATE",
                (rs,n) -> new long[]{rs.getLong(1),rs.getLong(2),rs.getLong(3)},ip);
        if (row[2] > now) return true;
        long count = row[1] > now - DAY ? row[0] + 1 : 1;
        boolean locked = count >= 5;
        db.update("UPDATE blog_admin_ip_guard SET failures=?,failure_at=?,login_until=? WHERE ip=?",
                locked ? 0 : count, now, locked ? now + DAY : 0, ip);
        return locked;
    }

    @Transactional
    public boolean authenticated(String ip) {
        ensureRow(ip);
        long until = db.queryForObject("SELECT GREATEST(login_until,traffic_until) FROM blog_admin_ip_guard WHERE ip=? FOR UPDATE",
                Long.class,ip);
        if (secondsLeft(until) > 0) return false;
        db.update("DELETE FROM blog_admin_ip_guard WHERE ip=?",ip);
        return true;
    }

    @Transactional
    public long banTraffic(String ip) {
        ensureRow(ip);
        long until = db.queryForObject("SELECT traffic_until FROM blog_admin_ip_guard WHERE ip=? FOR UPDATE",Long.class,ip);
        long remaining = secondsLeft(until);
        if (remaining > 0) return remaining;
        db.update("UPDATE blog_admin_ip_guard SET traffic_until=? WHERE ip=?",System.currentTimeMillis()+DAY,ip);
        mail.enqueue("admin-ip-"+UUID.randomUUID(), EmailNotificationType.ADMIN_IP_BANNED,
                null,site.getImage().getDeleteCodeEmail(),"博客后台异常高频访问已封禁",
                "<p>后台在一分钟内收到过多请求，已对来源 IP "+HtmlUtils.htmlEscape(ip)+" 封禁后台访问 24 小时。</p>");
        return TimeUnit.DAYS.toSeconds(1);
    }

    @Scheduled(fixedDelay=3600000,initialDelay=3600000)
    public void expire() {
        long now=System.currentTimeMillis();
        db.update("DELETE FROM blog_admin_ip_guard WHERE login_until<=? AND traffic_until<=? AND failure_at<=?",
                now,now,now-DAY);
    }
}
