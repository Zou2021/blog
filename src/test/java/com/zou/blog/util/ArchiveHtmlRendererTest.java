package com.zou.blog.util;

import com.zou.blog.model.domain.Article;
import com.zou.blog.model.dto.ArchiveBo;
import com.zou.blog.model.dto.ArchiveYearBo;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring5.SpringTemplateEngine;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.web.servlet.JavaxServletWebApplication;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class ArchiveHtmlRendererTest {

    @Test
    void producesTheSameMarkupAsTheFormerTemplate() {
        List<ArchiveYearBo> years = sampleYears();

        Element legacy = Jsoup.parse(renderLegacyTemplate(years)).selectFirst("section.archive-index-list");
        Document current = Jsoup.parseBodyFragment(
                "<section class=\"archive-index-list\" aria-label=\"文章归档\">" + ArchiveHtmlRenderer.render(years) + "</section>");

        assertThat(normalize(current.selectFirst("section.archive-index-list")))
                .isEqualTo(normalize(legacy));
    }

    @Test
    void escapesTitlesAndUrlsAndOnlyOpensTheNewestYear() {
        String html = ArchiveHtmlRenderer.render(sampleYears());
        assertThat(html).contains("&lt;script&gt;alert(1)&lt;/script&gt; &amp; 标题");
        assertThat(html).doesNotContain("<script>");
        assertThat(html).contains("href=\"/post/a&quot;b\"");
        Document doc = Jsoup.parseBodyFragment(html);
        assertThat(doc.select("details.archive-index-year")).hasSize(2);
        assertThat(doc.select("details.archive-index-year[open]")).hasSize(1);
        assertThat(doc.select("a.archive-index-entry")).hasSize(3);
    }

    @Test
    void emptyArchiveRendersNothingSoTheTemplateShowsItsEmptyState() {
        assertThat(ArchiveHtmlRenderer.render(Collections.<ArchiveYearBo>emptyList())).isEmpty();
        assertThat(ArchiveHtmlRenderer.render(null)).isEmpty();
    }

    private static List<ArchiveYearBo> sampleYears() {
        ArchiveYearBo y2026 = new ArchiveYearBo("2026");
        y2026.addMonth(month(9, article("8887bd24be", "<script>alert(1)</script> & 标题", 2026, 8, 22, 1226L),
                article("a\"b", "普通标题", 2026, 8, 3, null)));
        ArchiveYearBo y2025 = new ArchiveYearBo("2025");
        y2025.addMonth(month(12, article("old", "去年的文章", 2025, 11, 31, 7L)));
        return new ArrayList<>(Arrays.asList(y2026, y2025));
    }

    private static ArchiveBo month(int month, Article... articles) {
        ArchiveBo bo = new ArchiveBo();
        bo.setMonth(month);
        bo.setArticles(new ArrayList<>(Arrays.asList(articles)));
        return bo;
    }

    private static Article article(String url, String title, int year, int month, int day, Long views) {
        Article article = new Article();
        article.setArticleUrl(url);
        article.setArticleTitle(title);
        article.setArticleNewstime(new GregorianCalendar(year, month, day, 12, 0).getTime());
        article.setArticleViews(views);
        return article;
    }

    private static String renderLegacyTemplate(List<ArchiveYearBo> years) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("legacy/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        MockServletContext servletContext = new MockServletContext();
        WebContext context = new WebContext(JavaxServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse()), Locale.ROOT);
        context.setVariable("articleList", years);
        return engine.process("archive-list", context);
    }

    /** 去掉标签间空白、统一属性顺序后比较结构与文本。 */
    private static String normalize(Element element) {
        StringBuilder out = new StringBuilder();
        append(element, out);
        return out.toString();
    }

    private static void append(Element element, StringBuilder out) {
        out.append('<').append(element.tagName());
        element.attributes().asList().stream()
                .sorted((a, b) -> a.getKey().compareTo(b.getKey()))
                .forEach(a -> out.append(' ').append(a.getKey()).append("=\"").append(a.getValue()).append('"'));
        out.append('>').append(element.ownText().trim().replaceAll("\\s+", " "));
        for (Element child : element.children()) {
            append(child, out);
        }
        out.append("</").append(element.tagName()).append('>');
    }
}
