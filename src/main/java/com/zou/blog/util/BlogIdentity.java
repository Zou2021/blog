package com.zou.blog.util;

import com.zou.blog.model.dto.MaydayConst;

import java.net.URI;
import java.util.Locale;

public final class BlogIdentity {
    private BlogIdentity() {
    }

    public static String siteUrl() {
        String url = MaydayConst.OPTIONS.get("blog_url");
        return url == null || url.trim().isEmpty()
                ? "http://localhost:8091" : url.trim().replaceAll("/+$", "");
    }

    public static String ownerEmail() {
        String email = MaydayConst.OPTIONS.get("email_username");
        return email == null ? "" : email.trim();
    }

    public static String primaryMediaHost() {
        String domain = System.getenv("BLOG_QINIU_IMAGE_DOMAIN");
        if (domain == null || domain.trim().isEmpty()) {
            domain = System.getenv("BLOG_QINIU_COVER_DOMAIN");
        }
        return host(domain);
    }

    public static String coverMediaHost() {
        return host(System.getenv("BLOG_QINIU_COVER_DOMAIN"));
    }

    public static boolean isMediaHost(String host) {
        return host != null && !host.isEmpty()
                && (host.equalsIgnoreCase(primaryMediaHost()) || host.equalsIgnoreCase(coverMediaHost()));
    }

    public static boolean isSiteHost(String host) {
        return host != null && !host.isEmpty() && host.equalsIgnoreCase(host(siteUrl()));
    }

    private static String host(String url) {
        if (url == null || url.trim().isEmpty()) {
            return "";
        }
        try {
            String host = URI.create(url.trim()).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }
}
