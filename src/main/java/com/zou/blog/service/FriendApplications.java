package com.zou.blog.service;

import com.zou.blog.model.domain.Link;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.IDN;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class FriendApplications {
    private static final Pattern EDGE_SPACE = Pattern.compile("(?U)^[\\s\\uFEFF]+|[\\s\\uFEFF]+$");
    private static final Pattern AUTHORITY = Pattern.compile("(\\[[0-9a-fA-F:.]+\\]|[^:@%]+)(?::([0-9]+))?");
    private final JdbcTemplate db;
    public FriendApplications(JdbcTemplate db) { this.db = db; }

    private static final RowMapper<Link> APPLICATION = (rs, row) -> {
        Link link = new Link();
        link.setLinkId(rs.getInt("application_id"));
        link.setLinkName(rs.getString("link_name"));
        link.setLinkUrl(rs.getString("link_url"));
        link.setLinkLogo(rs.getString("link_logo"));
        link.setLinkDescribe(rs.getString("link_describe"));
        return link;
    };
    private static final String FIELDS = "application_id,link_name,link_url,link_logo,link_describe";

    public List<Link> pending() {
        return db.query("SELECT " + FIELDS + " FROM mayday_link_application ORDER BY application_id LIMIT 50", APPLICATION);
    }

    public void submit(Link form) {
        String name = text(form.getLinkName(), "站点名称");
        String url = address(form.getLinkUrl(), "站点链接");
        String logo = address(form.getLinkLogo(), "头像链接");
        String description = text(form.getLinkDescribe(), "站点描述");
        if (listed(url)) throw new IllegalArgumentException("这个站点已经在友链列表中了。");
        db.update("INSERT INTO mayday_link_application (link_name,link_url,link_logo,link_describe) VALUES (?,?,?,?)",
                name, url, logo, description);
    }

    @Transactional
    public boolean review(int id, boolean approve) {
        if (!approve) return db.update("DELETE FROM mayday_link_application WHERE application_id=?", id) == 1;
        List<Link> rows = db.query("SELECT " + FIELDS + " FROM mayday_link_application WHERE application_id=? FOR UPDATE", APPLICATION, id);
        if (rows.isEmpty()) return false;
        Link link = rows.get(0);
        if (!listed(link.getLinkUrl())) {
            db.update("INSERT INTO mayday_link (link_name,link_url,link_logo,link_describe) VALUES (?,?,?,?)",
                    link.getLinkName(), link.getLinkUrl(), link.getLinkLogo(), link.getLinkDescribe());
        }
        db.update("DELETE FROM mayday_link_application WHERE application_id=?", id);
        return true;
    }

    private boolean listed(String url) {
        String alternate = url.endsWith("/") ? url.substring(0, url.length()-1) : url + "/";
        return db.queryForObject("SELECT COUNT(*) FROM mayday_link WHERE link_url IN (?,?)", Integer.class, url, alternate) > 0;
    }

    private static String text(String input, String field) {
        String value = input == null ? "" : EDGE_SPACE.matcher(input).replaceAll("");
        if (value.isEmpty() || value.length() > 255) throw new IllegalArgumentException("请填写" + field + "，最多 255 个字符。");
        return value;
    }

    private static String address(String input, String field) {
        String value = text(input, field);
        try {
            URI uri = URI.create(value).normalize();
            String scheme = uri.getScheme();
            if (!("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)) ||
                    uri.getRawAuthority() == null) throw new IllegalArgumentException();
            Matcher authority = AUTHORITY.matcher(uri.getRawAuthority());
            if (!authority.matches()) throw new IllegalArgumentException();
            String host = authority.group(1);
            if (!host.startsWith("[")) {
                host = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES);
                if (host.indexOf('.') <= 0 || host.indexOf('.') == host.length() - 1) throw new IllegalArgumentException();
            }
            String port = authority.group(2);
            if (port != null && (Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535)) throw new IllegalArgumentException();
            String path = uri.getRawPath();
            String result = scheme.toLowerCase(Locale.ROOT) + "://" + host.toLowerCase(Locale.ROOT)
                    + (port == null ? "" : ":" + port)
                    + (path.isEmpty() ? "/" : path) + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery())
                    + (uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment());
            if (URI.create(result).getHost() == null) throw new IllegalArgumentException();
            return text(result, field);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(field + "需要填写完整的 http 或 https 网址。");
        }
    }
}
