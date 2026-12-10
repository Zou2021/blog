package com.zou.blog.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

/** 2026-09-24 第六轮：不带 www 跳转、分享配图代理、站内图片缓存。 */
class NginxSeoAndCacheContractTest {

    private static final String[] SECURITY_HEADERS = {
            "add_header Strict-Transport-Security \"max-age=31536000; includeSubDomains\" always;",
            "add_header X-Content-Type-Options \"nosniff\" always;",
            "add_header X-Frame-Options \"SAMEORIGIN\" always;",
            "add_header Referrer-Policy \"strict-origin-when-cross-origin\" always;"};

    @Test
    void bareDomainRedirectsToWwwKeepingTheMethodForWrites() throws IOException {
        String blog = blogServer();
        assertThat(blog).contains("if ($host = \"blog.example.com\") {")
                .contains("return 301 http://localhost:8091$request_uri;")
                .contains("return 308 http://localhost:8091$request_uri;");
        // 跳转必须在任何 location 之前的 server 层，否则被 location 截走
        assertThat(blog.indexOf("return 308 http://localhost:8091")).isLessThan(blog.indexOf("location "));

        // http 一跳直达 www，且 ACME 校验路径不受影响
        String http = nginx().substring(nginx().indexOf("listen 80;"));
        assertThat(http.indexOf("location ^~ /.well-known/acme-challenge/"))
                .isLessThan(http.indexOf("return 301 http://localhost:8091$request_uri;"));
    }

    @Test
    void ogImageProxyOnlyServesResizedBlogCoversWithTheSiteReferer() throws IOException {
        String location = block(blogServer(), "location ^~ /og-image/ {");
        assertThat(location)
                .contains("rewrite \"^/og-image/(blog_cover/[A-Za-z0-9_-]{1,64}\\.(?:jpe?g|png|webp))$\" /$1?imageMogr2/thumbnail/1200x%3E/format/jpg/quality/82 break;")
                .contains("return 404;")
                .contains("proxy_set_header Referer \"http://localhost:8091/\";")
                .contains("proxy_set_header Host media.example.com;")
                .contains("proxy_ssl_server_name on;")
                .contains("resolver ")
                .contains("limit_except GET")
                // 访客的 Cookie 与真实 IP 不外传给图床
                .contains("proxy_set_header Cookie \"\";")
                .contains("proxy_set_header X-Forwarded-For \"\";");
        // rewrite 命中才 break；不命中落到 return 404。顺序反了就是开放代理或全 404。
        assertThat(location.indexOf("rewrite \"^")).isLessThan(location.indexOf("return 404;"));
        // rewrite ... break 之后的 set 不会执行，proxy_pass 用到的变量必须先 set
        assertThat(location.indexOf("set $og_image_origin niu")).isLessThan(location.indexOf("rewrite \"^"));
        for (String header : SECURITY_HEADERS) {
            assertThat(location).contains(header);
        }
        // 七牛现场缩放每次 0.7 s 左右：nginx 缓存住，单独的区，发版清 blog_static 时不受影响
        assertThat(location).contains("proxy_cache og_image;", "proxy_cache_key \"og-image:$uri\";", "proxy_cache_valid 200 30d;");
        assertThat(nginx()).contains("keys_zone=og_image:");
        assertThat(new String(Files.readAllBytes(Paths.get("../zjh/deploy/deploy-total.sh")), StandardCharsets.UTF_8))
                .doesNotContain("/var/cache/nginx/og_image");
    }

    @Test
    void siteImagesGetThirtyDaysAndComeBeforeTheOneHourCatchAll() throws IOException {
        String blog = blogServer();
        String imageRule = "location ~* ^/(?:static/)?(?:img|images)/.*\\.(?:png|jpe?g|gif|svg|webp|ico)$ {";
        String catchAll = "location ~* \\.(?:css|js|mjs|png|jpe?g|gif|svg|webp|ico|woff2?)$ {";
        assertThat(blog).contains(imageRule).contains(catchAll);
        // 正则 location 按书写顺序匹配，写在通用规则后面就永远命中不到
        assertThat(blog.indexOf(imageRule)).isLessThan(blog.indexOf(catchAll));
        String location = block(blog, imageRule);
        assertThat(location).contains("add_header Cache-Control \"public, max-age=2592000\";")
                .contains("proxy_hide_header Cache-Control;")
                .contains("proxy_pass http://127.0.0.1:8091;");
        for (String header : SECURITY_HEADERS) {
            assertThat(location).contains(header);
        }
    }

    @Test
    void chatDomainAnswers404ForSitemapAndFeedInsteadOfRedirectingToLogin() throws IOException {
        // 2026-09-20~24：/sitemap.xml、/feed 落进 chat 的 JWT 鉴权 302 到登录页 43+ 次，只有扫描器和旧订阅器在打
        String chat = chatServer();
        for (String path : new String[]{"/sitemap.xml", "/feed", "/feed/"}) {
            assertThat(block(chat, "location = " + path + " {")).contains("return 404;");
        }
        // robots.txt 仍由 nginx 直接给，且只放行 zepp
        assertThat(block(chat, "location = /robots.txt {")).contains("Allow: /zepp/");
    }

    private static String chatServer() throws IOException {
        String nginx = nginx();
        int start = nginx.indexOf("server_name www.ai.example.invalid ai.example.invalid;");
        return nginx.substring(start, nginx.indexOf("listen 80;", start));
    }

    private static String nginx() throws IOException {
        return new String(Files.readAllBytes(Paths.get("../zjh/deploy/nginx.conf")), StandardCharsets.UTF_8)
                .replace("\r", "");
    }

    private static String blogServer() throws IOException {
        String nginx = nginx();
        int start = nginx.indexOf("server_name www.blog.example.com blog.example.com;");
        return nginx.substring(start, nginx.indexOf("server_name www.ai.example.invalid ai.example.invalid;", start));
    }

    /** 从 opening 开始按花括号配平取出整个块。 */
    private static String block(String text, String opening) {
        int start = text.indexOf(opening);
        assertThat(start).as(opening).isGreaterThanOrEqualTo(0);
        int depth = 0;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return text.substring(start, i + 1);
            }
        }
        throw new AssertionError("unbalanced block " + opening);
    }
}
