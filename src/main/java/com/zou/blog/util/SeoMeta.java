package com.zou.blog.util;

import com.zou.blog.model.domain.Article;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 前台页面 head 里的搜索与分享信息：规范地址、描述、分享卡片的类型和配图。
 *
 * <p>由 IndexInterceptor 在控制器之后计算（这时模型里已经有 article、type 等），
 * 以 {@code seo} 放进请求，header.html 统一输出。</p>
 *
 * <ul>
 *   <li><b>规范地址</b>：一律落到 www 主域名。/about 与 /links 是同一个留言板，
 *   /index、/page/1 就是首页，分类/标签第 1 页不带页码，文章带不带 .html 是同一篇。
 *   搜索结果页不给规范地址，改为 noindex（结果随关键词变，不该被收录）。</li>
 *   <li><b>描述</b>：文章/自建页面用摘要；分类、标签按名称拼一句；其余用后台「SEO 描述」，
 *   后台没填就用 {@link #DEFAULT_SITE_DESCRIPTION}。</li>
 *   <li><b>分享配图</b>：封面在 niu 图床上，而 niu 的防盗链拒绝不带 Referer 的请求，
 *   QQ、Telegram 等抓取分享卡片时恰好不带 Referer。所以 blog_cover/ 下的封面改走
 *   本站 /og-image/ 路径，由 nginx 带上 Referer 取 1200 宽的缩略图（见 nginx.conf）。</li>
 * </ul>
 */
public final class SeoMeta {

    public static final String DEFAULT_SITE_DESCRIPTION =
            "Mayday 的个人博客：Java 后端开发、AI 应用实践、线上问题排查笔记，以及生活里的点点滴滴。";

    static final String DEFAULT_SITE_URL = "http://localhost:8091";

    private static final int MAX_DESCRIPTION_LENGTH = 160;

    private static final Pattern NIU_COVER = Pattern.compile(
            "^https?://niu\\.example\\.com/(blog_cover/[A-Za-z0-9_-]+\\.(?:jpe?g|png|webp))(?:[?#].*)?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FIRST_PAGE = Pattern.compile("^/(category|tags)/([^/]+)/1$");
    private static final Pattern POST_HTML = Pattern.compile("^/post/([^/]+)\\.html$");

    private final String canonical;
    private final String description;
    private final String ogType;
    private final String ogImage;
    private final boolean noindex;

    private SeoMeta(String canonical, String description, String ogType, String ogImage, boolean noindex) {
        this.canonical = canonical;
        this.description = description;
        this.ogType = ogType;
        this.ogImage = ogImage;
        this.noindex = noindex;
    }

    /**
     * @param requestUri  原始请求路径（未解码，不含 query）
     * @param model       控制器放进模型的属性
     * @param options     后台设置（blog_url、blog_name、seo_describe）
     */
    public static SeoMeta of(String requestUri, Map<String, Object> model, Map<String, String> options) {
        String site = siteUrl(options);
        String path = normalizePath(requestUri);
        boolean search = path.equals("/search") || path.startsWith("/search/");

        Object article = model == null ? null : model.get("article");
        String summary = null;
        String thumbnail = null;
        if (article instanceof Article) {
            Article a = (Article) article;
            summary = a.getArticleSummary();
            thumbnail = a.getArticleThumbnail();
        }

        String description;
        if (hasText(summary)) {
            description = summary;
        } else {
            Object type = model == null ? null : model.get("type");
            Object keywords = model == null ? null : model.get("keywords");
            String blogName = options == null ? null : options.get("blog_name");
            if (("分类".equals(type) || "标签".equals(type)) && keywords != null && hasText(keywords.toString())) {
                description = "「" + keywords + "」" + type + "下的全部文章 · " + (hasText(blogName) ? blogName : "Mayday");
            } else {
                String configured = options == null ? null : options.get("seo_describe");
                description = hasText(configured) ? configured : DEFAULT_SITE_DESCRIPTION;
            }
        }

        boolean isPost = path.startsWith("/post/");
        return new SeoMeta(
                search ? null : site + path,
                clip(description),
                isPost ? "article" : "website",
                ogImage(thumbnail, site),
                search);
    }

    static String normalizePath(String requestUri) {
        String path = requestUri == null || requestUri.isEmpty() ? "/" : requestUri;
        int cut = path.indexOf('?');
        if (cut >= 0) {
            path = path.substring(0, cut);
        }
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (path.equals("/index") || path.equals("/page/1")) {
            return "/";
        }
        if (path.equals("/about")) {
            return "/links";
        }
        Matcher firstPage = FIRST_PAGE.matcher(path);
        if (firstPage.matches()) {
            return "/" + firstPage.group(1) + "/" + firstPage.group(2);
        }
        Matcher postHtml = POST_HTML.matcher(path);
        if (postHtml.matches()) {
            return "/post/" + postHtml.group(1);
        }
        return path;
    }

    static String ogImage(String thumbnail, String site) {
        if (!hasText(thumbnail)) {
            return null;
        }
        Matcher cover = NIU_COVER.matcher(thumbnail.trim());
        if (cover.matches()) {
            return site + "/og-image/" + cover.group(1);
        }
        // 其他图床的封面没有防盗链问题，但 niu 上非 blog_cover/ 的图同样会被拒，干脆不给。
        if (thumbnail.startsWith("https://") && !QiniuImageUrl.isMediaUrl(thumbnail)) {
            return thumbnail.trim();
        }
        return null;
    }

    private static String siteUrl(Map<String, String> options) {
        String configured = options == null ? null : options.get("blog_url");
        String site = hasText(configured) ? configured.trim() : DEFAULT_SITE_URL;
        while (site.endsWith("/")) {
            site = site.substring(0, site.length() - 1);
        }
        // 规范地址必须是 www：不带 www 的域名由 nginx 301 过来，写成它会让搜索引擎来回跳。
        return site;
    }

    private static String clip(String text) {
        String collapsed = text.replaceAll("\\s+", " ").trim();
        if (collapsed.codePointCount(0, collapsed.length()) <= MAX_DESCRIPTION_LENGTH) {
            return collapsed;
        }
        int end = collapsed.offsetByCodePoints(0, MAX_DESCRIPTION_LENGTH - 1);
        return collapsed.substring(0, end) + "…";
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    public String getCanonical() {
        return canonical;
    }

    public String getDescription() {
        return description;
    }

    public String getOgType() {
        return ogType;
    }

    public String getOgImage() {
        return ogImage;
    }

    public boolean isNoindex() {
        return noindex;
    }
}
