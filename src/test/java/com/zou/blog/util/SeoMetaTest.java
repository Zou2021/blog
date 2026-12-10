package com.zou.blog.util;

import com.zou.blog.model.domain.ArticleCustom;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SeoMetaTest {

    private static final Map<String, String> OPTIONS = options("http://localhost:8091", null);

    @Test
    void canonicalCollapsesAliasesOntoOneAddressOnTheWwwHost() {
        assertThat(canonical("/")).isEqualTo("http://localhost:8091/");
        assertThat(canonical("/index")).isEqualTo("http://localhost:8091/");
        assertThat(canonical("/page/1")).isEqualTo("http://localhost:8091/");
        assertThat(canonical("/page/2")).isEqualTo("http://localhost:8091/page/2");
        assertThat(canonical("/about")).isEqualTo("http://localhost:8091/links");
        assertThat(canonical("/links/")).isEqualTo("http://localhost:8091/links");
        assertThat(canonical("/post/4TBX6qzIKSp.html")).isEqualTo("http://localhost:8091/post/4TBX6qzIKSp");
        assertThat(canonical("/category/java/1")).isEqualTo("http://localhost:8091/category/java");
        assertThat(canonical("/tags/%E9%9D%A2%E7%BB%8F/1")).isEqualTo("http://localhost:8091/tags/%E9%9D%A2%E7%BB%8F");
        assertThat(canonical("/tags/java-interview/3")).isEqualTo("http://localhost:8091/tags/java-interview/3");
    }

    @Test
    void canonicalNeverPointsAtTheBareDomainEvenIfTheSettingDoes() {
        // nginx 把 blog.example.com 301 到 www；canonical 再指回去会让搜索引擎来回跳。
        SeoMeta meta = SeoMeta.of("/archives", Collections.emptyMap(), options("http://127.0.0.1:8091/", null));
        assertThat(meta.getCanonical()).isEqualTo("http://localhost:8091/archives");
        assertThat(SeoMeta.of("/", null, null).getCanonical()).isEqualTo("http://localhost:8091/");
    }

    @Test
    void searchResultsAreNoindexAndHaveNoCanonical() {
        SeoMeta meta = SeoMeta.of("/search", Collections.emptyMap(), OPTIONS);
        assertThat(meta.isNoindex()).isTrue();
        assertThat(meta.getCanonical()).isNull();
        assertThat(SeoMeta.of("/search/java/2", Collections.emptyMap(), OPTIONS).isNoindex()).isTrue();
        assertThat(SeoMeta.of("/searching-tips", Collections.emptyMap(), OPTIONS).isNoindex()).isFalse();
        assertThat(SeoMeta.of("/", Collections.emptyMap(), OPTIONS).isNoindex()).isFalse();
    }

    @Test
    void descriptionPrefersTheArticleSummaryThenTaxonomyThenTheSiteSetting() {
        ArticleCustom article = new ArticleCustom();
        article.setArticleSummary("  第一行\n\n  第二行  ");
        assertThat(SeoMeta.of("/post/x", model("article", article), OPTIONS).getDescription()).isEqualTo("第一行 第二行");

        Map<String, Object> category = model("type", "分类");
        category.put("keywords", "Java");
        assertThat(SeoMeta.of("/category/java", category, options("http://localhost:8091", null)).getDescription())
                .isEqualTo("「Java」分类下的全部文章 · Mayday");

        // 搜索页的 keywords 是访客输入，不拼进描述
        Map<String, Object> search = model("type", "搜索");
        search.put("keywords", "java");
        assertThat(SeoMeta.of("/search", search, OPTIONS).getDescription()).isEqualTo(SeoMeta.DEFAULT_SITE_DESCRIPTION);

        assertThat(SeoMeta.of("/", Collections.emptyMap(), options("http://localhost:8091", "后台填的描述")).getDescription())
                .isEqualTo("后台填的描述");
        assertThat(SeoMeta.of("/", Collections.emptyMap(), options("http://localhost:8091", "   ")).getDescription())
                .isEqualTo(SeoMeta.DEFAULT_SITE_DESCRIPTION);

        // 文章没写摘要时退回站点描述，而不是输出空的 description
        ArticleCustom noSummary = new ArticleCustom();
        assertThat(SeoMeta.of("/post/y", model("article", noSummary), OPTIONS).getDescription())
                .isEqualTo(SeoMeta.DEFAULT_SITE_DESCRIPTION);
    }

    @Test
    void longDescriptionsAreClippedWithoutSplittingSurrogatePairs() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            text.append("😀");
        }
        ArticleCustom article = new ArticleCustom();
        article.setArticleSummary(text.toString());
        String description = SeoMeta.of("/post/x", model("article", article), OPTIONS).getDescription();
        assertThat(description.codePointCount(0, description.length())).isEqualTo(160);
        assertThat(description).endsWith("😀…");
    }

    @Test
    void niuCoversGoThroughTheSameSiteProxyBecauseCrawlersSendNoReferer() {
        assertThat(SeoMeta.ogImage("https://media.example.com/blog_cover/115.jpg", "http://localhost:8091"))
                .isEqualTo("http://localhost:8091/og-image/blog_cover/115.jpg");
        assertThat(SeoMeta.ogImage("http://media.example.com/blog_cover/a_b-1.PNG?imageMogr2/thumbnail/720x", "http://localhost:8091"))
                .isEqualTo("http://localhost:8091/og-image/blog_cover/a_b-1.PNG");
        // niu 上 blog_cover/ 以外的图，nginx 不代理，干脆不给
        assertThat(SeoMeta.ogImage("https://media.example.com/img/mine.jpg", "http://localhost:8091")).isNull();
        assertThat(SeoMeta.ogImage("https://media.example.com/blog_cover/../img/x.jpg", "http://localhost:8091")).isNull();
        // 其他 https 图床没有防盗链问题，原样使用
        assertThat(SeoMeta.ogImage("https://assets.example.com/a.png", "http://localhost:8091")).isEqualTo("https://assets.example.com/a.png");
        assertThat(SeoMeta.ogImage("/upload/2021/a.png", "http://localhost:8091")).isNull();
        assertThat(SeoMeta.ogImage(null, "http://localhost:8091")).isNull();
    }

    @Test
    void onlyPostsAreArticlesForShareCards() {
        ArticleCustom article = new ArticleCustom();
        article.setArticleThumbnail("https://media.example.com/blog_cover/7.jpg");
        SeoMeta post = SeoMeta.of("/post/abc", model("article", article), OPTIONS);
        assertThat(post.getOgType()).isEqualTo("article");
        assertThat(post.getOgImage()).isEqualTo("http://localhost:8091/og-image/blog_cover/7.jpg");
        assertThat(SeoMeta.of("/about-me", model("article", article), OPTIONS).getOgType()).isEqualTo("website");
    }

    private static String canonical(String uri) {
        return SeoMeta.of(uri, Collections.emptyMap(), OPTIONS).getCanonical();
    }

    private static Map<String, Object> model(String key, Object value) {
        Map<String, Object> model = new HashMap<>();
        model.put(key, value);
        return model;
    }

    private static Map<String, String> options(String blogUrl, String description) {
        Map<String, String> options = new HashMap<>();
        options.put("blog_url", blogUrl);
        options.put("blog_name", "Mayday");
        if (description != null) {
            options.put("seo_describe", description);
        }
        return options;
    }
}
