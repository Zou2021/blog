package com.zou.blog.web.controller.front;

import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Category;
import com.zou.blog.model.domain.Tag;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.model.enums.ArticleStatus;
import com.zou.blog.model.enums.PostType;
import com.zou.blog.service.ArticleService;
import com.zou.blog.service.CategoryService;
import com.zou.blog.service.TagService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

/**
 * robots.txt 与 sitemap.xml。
 *
 * <p>以前这两个地址落在自建页面的 /{articleUrl} 上，返回 200 的 404 模板：搜索引擎既拿不到站点地图，
 * 还把错误页当成了正常页面。</p>
 */
@RestController
public class SeoController {

    static final String DEFAULT_SITE = "http://localhost:8091";
    /** 链接字段为空的条目用它占位，写入时整条跳过。 */
    private static final String MISSING = "\u0000missing";
    private static final CacheControl ONE_HOUR = CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic();
    /**
     * SEO 工具的爬虫。2026-09-20~24 的日志里它们占页面请求约 12%（SERanking 1231、Semrush 1200、Ahrefs 381、
     * MJ12 317、Barkrowler 276 次），只为给别人做外链分析，不会带来任何访客。搜索引擎与 AI 抓取不在此列。
     */
    static final String[] SEO_TOOL_CRAWLERS = {
            "SemrushBot", "AhrefsBot", "MJ12bot", "Barkrowler", "SERankingBacklinksBot",
            "DotBot", "DataForSeoBot", "BLEXBot", "serpstatbot", "QlyzeBot"};
    /** 页面声明的是 /img/favicon.ico，但浏览器和不少客户端直接请求根路径，以前落到自建页面路由返回 404 页。 */
    private static final Resource FAVICON = new ClassPathResource("static/img/favicon.ico");
    private static final MediaType ICON = MediaType.parseMediaType("image/x-icon");

    private final ArticleService articleService;
    private final CategoryService categoryService;
    private final TagService tagService;

    @Autowired
    public SeoController(ArticleService articleService, CategoryService categoryService, TagService tagService) {
        this.articleService = articleService;
        this.categoryService = categoryService;
        this.tagService = tagService;
    }

    @GetMapping(value = "/robots.txt", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> robots() {
        StringBuilder body = new StringBuilder("User-agent: *\n"
                + "Disallow: /admin\n"
                + "Disallow: /install\n"
                + "Disallow: /comments/\n"
                + "\n");
        for (String crawler : SEO_TOOL_CRAWLERS) {
            body.append("User-agent: ").append(crawler).append("\nDisallow: /\n\n");
        }
        body.append("Sitemap: ").append(site()).append("/sitemap.xml\n");
        return ResponseEntity.ok().cacheControl(ONE_HOUR).body(body.toString());
    }

    @GetMapping(value = "/favicon.ico")
    public ResponseEntity<Resource> favicon() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic())
                .contentType(ICON)
                .body(FAVICON);
    }

    @GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> sitemap() {
        String site = site();
        StringBuilder xml = new StringBuilder(64 * 1024);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                .append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        url(xml, site + "/", null);
        url(xml, site + "/archives", null);
        url(xml, site + "/links", null);
        url(xml, site + "/friends", null);
        for (ArticleCustom entry : safe(articleService.findSitemapEntries(ArticleStatus.PUBLISH.getStatus()))) {
            if (PostType.POST_TYPE_POST.getValue().equals(entry.getArticlePost())) {
                url(xml, site + "/post/" + segment(entry.getArticleUrl()), lastModified(entry));
            } else if (PostType.POST_TYPE_PAGE.getValue().equals(entry.getArticlePost())) {
                url(xml, site + "/" + segment(entry.getArticleUrl()), lastModified(entry));
            }
        }
        for (Category category : safe(categoryService.findCategory())) {
            url(xml, site + "/category/" + segment(category.getCategoryUrl()), null);
        }
        for (Tag tag : safe(tagService.findTags())) {
            url(xml, site + "/tags/" + segment(tag.getTagUrl()), null);
        }
        xml.append("</urlset>\n");
        return ResponseEntity.ok().cacheControl(ONE_HOUR).body(xml.toString());
    }

    private static void url(StringBuilder xml, String location, Date lastModified) {
        if (location.endsWith("/" + MISSING)) {
            return;
        }
        xml.append("  <url><loc>").append(HtmlUtils.htmlEscape(location)).append("</loc>");
        if (lastModified != null) {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX");
            format.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
            xml.append("<lastmod>").append(format.format(lastModified)).append("</lastmod>");
        }
        xml.append("</url>\n");
    }

    private static Date lastModified(ArticleCustom article) {
        return article.getArticleUpdatetime() != null ? article.getArticleUpdatetime() : article.getArticleNewstime();
    }

    private static String segment(String value) {
        return value == null || value.trim().isEmpty() ? MISSING : UriUtils.encodePathSegment(value.trim(), StandardCharsets.UTF_8);
    }

    private static <T> List<T> safe(List<T> list) {
        return list == null ? Collections.<T>emptyList() : list;
    }

    static String site() {
        String configured = MaydayConst.OPTIONS == null ? null : MaydayConst.OPTIONS.get("blog_url");
        String site = configured == null || configured.trim().isEmpty() ? DEFAULT_SITE : configured.trim();
        while (site.endsWith("/")) {
            site = site.substring(0, site.length() - 1);
        }
        return site;
    }
}
