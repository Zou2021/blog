package com.zou.blog.ui;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring5.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JavaxServletWebApplication;

import java.util.Arrays;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class BrowseAndRecoveryRenderingTest {
    @Test
    void searchResultsKeepTheListingWithoutASecondSearchForm() throws java.io.IOException {
        for (String theme : Arrays.asList("pinghsu", "firefly", "journal", "bento", "galaxy", "pictorial", "paper")) {
            String page = TemplateResources.read("templates/themes/" + theme + "/page-category.html");
            assertThat(page).as(theme).doesNotContain("blog-search-refine", "继续找一篇手记", "searchRefine(");
            assertThat(page).as(theme).contains("keywords", "articles");
        }
    }

    @Test
    void allErrorPagesRenderWithoutOptionsOrExternalDecorationRequests() {
        for (String prefix : Arrays.asList("", "/blog")) {
            for (String code : Arrays.asList("400", "404", "500")) {
                Document doc = Jsoup.parse(engine().process("error/" + code, context(prefix)));
                assertThat(doc.select("h1")).hasSize(1);
                assertThat(doc.select(".nf-code").text()).isEqualTo(code);
                assertThat(doc.select(".nf-links a")).hasSize(3);
                assertThat(doc.select("form input[name=q]")).hasSize(1);
                assertThat(doc.select("script[src^=http], script:not([src])")).isEmpty();
                assertThat(doc.select("link[href='" + prefix + "/css/extracted/error-404.css']")).hasSize(1);
                assertThat(doc.html()).doesNotContain("eval(", "{{ time }}", "bing.com");
            }
        }
    }

    private SpringTemplateEngine engine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return engine;
    }

    private WebContext context(String prefix) {
        MockServletContext servlet = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servlet);
        request.setContextPath(prefix);
        request.setRequestURI(prefix + "/missing");
        return new WebContext(JavaxServletWebApplication.buildApplication(servlet)
                .buildExchange(request, new MockHttpServletResponse()), Locale.CHINA);
    }
}
