package com.zou.blog.web.controller.front;

import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Category;
import com.zou.blog.model.domain.Tag;
import com.zou.blog.service.ArticleService;
import com.zou.blog.service.CategoryService;
import com.zou.blog.service.TagService;
import com.zou.blog.web.controller.admin.BaseController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SeoControllerTest {

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void robotsKeepsCrawlersOutOfTheAdminAndPointsAtTheSitemap() {
        ResponseEntity<String> robots = controller(mock(ArticleService.class)).robots();
        assertThat(robots.getBody())
                .contains("User-agent: *")
                .contains("Disallow: /admin")
                .contains("Sitemap: http://localhost:8091/sitemap.xml");
        assertThat(robots.getHeaders().getCacheControl()).contains("max-age=3600");
    }

    @Test
    void robotsTurnsAwaySeoToolCrawlersButNotSearchEngines() {
        // 2026-09-20~24 日志：SEO 工具爬虫占页面请求约 12%，不带来任何访客
        String robots = controller(mock(ArticleService.class)).robots().getBody();
        for (String crawler : new String[]{"SemrushBot", "AhrefsBot", "MJ12bot", "Barkrowler", "SERankingBacklinksBot"}) {
            assertThat(robots).contains("User-agent: " + crawler + "\nDisallow: /\n");
        }
        assertThat(robots).doesNotContain("Googlebot").doesNotContain("Baiduspider").doesNotContain("bingbot");
        // 通用规则仍只挡后台，且站点地图在最后
        assertThat(robots).startsWith("User-agent: *\nDisallow: /admin\n");
        assertThat(robots).endsWith("Sitemap: http://localhost:8091/sitemap.xml\n");
    }

    @Test
    void faviconIsServedFromTheRootPathWithALongCache() throws Exception {
        // 页面声明的是 /img/favicon.ico，但浏览器直接请求根路径：5 天 681 次 404
        ResponseEntity<Resource> icon = controller(mock(ArticleService.class)).favicon();
        assertThat(icon.getStatusCodeValue()).isEqualTo(200);
        assertThat(icon.getHeaders().getContentType()).hasToString("image/x-icon");
        assertThat(icon.getHeaders().getCacheControl()).contains("max-age=604800");
        assertThat(icon.getBody().contentLength()).isGreaterThan(0);
    }

    @Test
    void sitemapListsPostsPagesCategoriesAndTagsWithoutLoadingArticleBodies() {
        ArticleService articles = mock(ArticleService.class);
        when(articles.findSitemapEntries(0)).thenReturn(Arrays.asList(
                entry("8887bd24be", "post"), entry("about-me", "page"), entry(null, "post"), entry("x", "unknown")));

        String xml = controller(articles).sitemap().getBody();

        assertThat(xml).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        assertThat(xml).contains("<loc>http://localhost:8091/</loc>");
        assertThat(xml).contains("<loc>http://localhost:8091/archives</loc>");
        assertThat(xml).contains("<loc>http://localhost:8091/post/8887bd24be</loc><lastmod>");
        assertThat(xml).contains("<loc>http://localhost:8091/about-me</loc>");
        assertThat(xml).contains("<loc>http://localhost:8091/category/%E5%90%8E%E7%AB%AF</loc>");
        assertThat(xml).contains("<loc>http://localhost:8091/tags/spring-boot</loc>");
        assertThat(xml).doesNotContain("missing").doesNotContain("/x<");
        assertThat(xml).endsWith("</urlset>\n");
        // 站点地图不能走 SELECT * 的 findAllArticle
        verify(articles, never()).findAllArticle(anyInt(), anyString());
    }

    @Test
    void notFoundPagesAnswerWithA404StatusInsteadOf200() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest(), response));

        assertThat(new BaseController().render_404()).isEqualTo("error/404");
        assertThat(response.getStatus()).isEqualTo(404);
    }

    private static SeoController controller(ArticleService articles) {
        CategoryService categories = mock(CategoryService.class);
        Category backend = new Category();
        backend.setCategoryUrl("后端");
        when(categories.findCategory()).thenReturn(Collections.singletonList(backend));
        TagService tags = mock(TagService.class);
        Tag tag = new Tag();
        tag.setTagUrl("spring-boot");
        when(tags.findTags()).thenReturn(Collections.singletonList(tag));
        return new SeoController(articles, categories, tags);
    }

    private static ArticleCustom entry(String url, String post) {
        ArticleCustom article = new ArticleCustom();
        article.setArticleUrl(url);
        article.setArticlePost(post);
        article.setArticleNewstime(new Date(0));
        article.setArticleUpdatetime(new Date());
        return article;
    }
}
