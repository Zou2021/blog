package com.zou.blog.ui;

import com.zou.blog.config.thymeleaf.dialect.ThSysDialect;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.web.controller.admin.ArticleController;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring5.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.templateresolver.StringTemplateResolver;
import org.thymeleaf.web.servlet.JavaxServletWebApplication;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The live publishing frame renders the selected theme, without changing its host protocol. */
class AdminArticlePreviewContractTest {
    private static final List<String> THEMES = Arrays.asList("pinghsu", "paper", "pictorial", "bento", "galaxy", "firefly", "journal");
    private static final List<String> PREFIXES = Arrays.asList("airjournal", "pp", "pc", "bt", "gx", "ff", "ff");
    private static final List<String> CARDS = Arrays.asList("air-article-card", "pp-article-main", "pc-post-main", "bt-post-column", "gx-post-main", "ff-article-card", "ff-article-card");
    private static final String FRAME_CSS = "/css/extracted/part-article_preview.css";

    @Test
    void previewFrameLoadsEveryStylesheetOfThePublishedArticlePageInTheSameOrder() throws IOException {
        // Render the actual head fragments and link nodes. This evaluates th:if and shared
        // components/head fragments instead of treating inactive raw source links as loaded CSS.
        StringBuilder source = new StringBuilder(headSource("templates/themes/pinghsu/header.html"));
        for (Element link : Jsoup.parse(resource("templates/themes/pinghsu/post.html")).select("link[rel=stylesheet]")) source.append(link.outerHtml());
        source.append(headSource("templates/themes/pinghsu/footer.html"));
        List<String> published = loadedStylesheets(renderCssProbe(source.toString(), "pinghsu"));
        published.removeIf(href -> href.contains("home-hero") || href.contains("music-player") || href.contains("search-optimize")
                || href.contains("toast") || href.contains("pinghsu-footer") || href.contains("back-to-top"));
        List<String> expected = new ArrayList<>(published); expected.add(FRAME_CSS);
        assertThat(loadedStylesheets(frame("pinghsu"))).as("Pinghsu preview must retain the real published cascade exactly").containsExactlyElementsOf(expected);
    }

    @Test
    void allSevenRenderedThemesUseTheCurrentPresentationAndTheFinalSharedLayer() throws IOException {
        for (int i=0; i<THEMES.size(); i++) {
            String theme=THEMES.get(i), prefix=PREFIXES.get(i);
            Document preview=Jsoup.parse(frame(theme)); List<String> css=loadedStylesheets(preview.html());
            assertThat(preview.body().classNames()).as(theme).contains("article-preview-frame", prefix+"-page", prefix+"-article");
            assertThat(preview.selectFirst(".main-content").hasClass(CARDS.get(i))).as(theme+" article card").isTrue();
            assertThat(preview.select("#post-content #article-content-wrapper #article-content.article-content-full")).hasSize(1);
            assertThat(preview.select("#previewTitle")).hasSize(1);
            assertThat(css.get(css.size()-1)).isEqualTo(FRAME_CSS);
            if (!"pinghsu".equals(theme)) {
                String themeCss="/css/themes/"+theme+"/theme.css";
                List<String> publishedHead=loadedStylesheets(renderCssProbe(headSource("templates/themes/"+theme+"/header.html"),theme));
                List<String> finalPublicLayers=publishedHead.subList(publishedHead.size()-3,publishedHead.size());
                assertThat(finalPublicLayers).as(theme+" published presentation").containsExactly(themeCss,"/css/site-components.css","/css/comment-emoji-optical.css");
                assertThat(css.subList(css.size()-4,css.size())).as(theme+" preview final presentation").containsExactly(themeCss,"/css/site-components.css","/css/comment-emoji-optical.css",FRAME_CSS);
                assertThat(preview.selectFirst("#post-content").hasClass(prefix+"-prose")).as(theme+" prose").isTrue();
                assertThat(preview.body().hasClass("airjournal-page")).as("Do not reactivate Pinghsu body rules for "+theme).isFalse();
                assertThat(css.lastIndexOf("/css/airjournal.css")).isLessThan(css.indexOf(themeCss));
                assertThat(css.lastIndexOf("/css/themes/pinghsu/theme.css")).isLessThan(css.indexOf(themeCss));
            }
            if ("bento".equals(theme)) assertThat(preview.select(".bt-post-column > .bt-reading")).hasSize(1);
            if ("galaxy".equals(theme)) assertThat(preview.select(".gx-post-main > .gx-reading")).hasSize(1);
        }
    }

    @Test
    void previewFrameMirrorsTheArticleContentContainerAndTheme() throws IOException {
        assertThat(Jsoup.parse(frame(null)).body().classNames()).contains("airjournal-page", "airjournal-article", "article-preview-frame");
        String source=resource("templates/admin/part/article_preview.html");
        assertThat(source).contains("localStorage.getItem('blog-color-theme')");
        assertThat(source).contains("window.parent.document.documentElement");
    }

    @Test
    void bothEditorsHostThePreviewColumnAndWireTheSharedScript() throws IOException {
        for (String page : new String[]{"admin_new_article", "admin_edit_article"}) {
            String html=resource("templates/admin/"+page+".html");
            assertThat(html).as(page).contains("class=\"col-md-8 article-editor-col\"", "class=\"col-md-4 article-settings-col\"", "<div class=\"article-preview-col\">", "data-src=\"/admin/article/preview\"");
            assertThat(html).doesNotContain(" src=\"/admin/article/preview\"");
            assertThat(html).contains("th:src=\"@{/js/admin-article-preview.js}\"", "AdminArticlePreview.attach(function () { return simplemde; }", "simplemde.markdown(contentMd)");
            for (String theme:THEMES) {
                Map<String,Object> model=new HashMap<>(AdminLayoutSnapshots.previewModels().get(page)); model.put("blogTheme",theme);
                Element iframe=Jsoup.parse(AdminLayoutSnapshots.render("admin/"+page,model)).selectFirst("#articlePreviewFrame");
                assertThat(iframe.attr("data-src")).as(page+" theme propagation").isEqualTo("/admin/article/preview?theme="+theme);
                assertThat(iframe.hasAttr("src")).isFalse();
            }
        }
    }

    @Test
    void previewRendersWithThePublishingMarkdownAndOnlyOnDesktop() throws IOException {
        String script=resource("static/js/admin-article-preview.js");
        assertThat(script).contains("instance.markdown(markdown)", "window.matchMedia('(min-width: 1200px)')");
        String css=resource("static/css/admin-responsive.css");
        int hidden=css.indexOf(".article-preview-col {\n    display: none;\n}");
        assertThat(hidden).isGreaterThan(0);
        assertThat(css.indexOf("@media (min-width: 1200px) {\n    .admin-article-editor-page #articleFrom > .row {")).isGreaterThan(hidden);
    }

    @Test
    void controllerServesThePreviewShell() throws Exception {
        GetMapping mapping=ArticleController.class.getMethod("previewFrame").getAnnotation(GetMapping.class);
        assertThat(mapping.value()).containsExactly("/preview");
        assertThat(new ArticleController().previewFrame()).isEqualTo("admin/part/article_preview");
    }

    private String frame(String theme) {
        Map<String,Object> model=new HashMap<>(); model.put("blogTheme",theme);
        return AdminLayoutSnapshots.render("admin/part/article_preview",model);
    }

    private List<String> loadedStylesheets(String rendered) {
        List<String> result=new ArrayList<>();
        for(Element link:Jsoup.parse(rendered).select("link[rel=stylesheet][href]")) result.add(link.attr("href").split("\\?",2)[0]);
        return result;
    }

    private String headSource(String path) throws IOException {
        String html=resource(path); int start=html.indexOf('>',html.indexOf("<head"))+1, end=html.indexOf("</head>",start);
        assertThat(start).isGreaterThan(0); assertThat(end).isGreaterThan(start);
        return html.substring(start,end);
    }

    private String renderCssProbe(String head, String theme) {
        ClassLoaderTemplateResolver files=new ClassLoaderTemplateResolver(); files.setPrefix("templates/"); files.setSuffix(".html"); files.setCharacterEncoding("UTF-8"); files.setOrder(2);
        StringTemplateResolver inline=new StringTemplateResolver(); inline.setResolvablePatterns(Collections.singleton("<!DOCTYPE*")); inline.setOrder(1);
        SpringTemplateEngine engine=new SpringTemplateEngine(); engine.addTemplateResolver(inline); engine.addTemplateResolver(files); engine.addDialect(new ThSysDialect());
        MockServletContext servlet=new MockServletContext(); MockHttpServletRequest request=new MockHttpServletRequest(servlet); request.setRequestURI("/post/preview");
        WebContext context=new WebContext(JavaxServletWebApplication.buildApplication(servlet).buildExchange(request,new MockHttpServletResponse()),Locale.ROOT);
        Map<String,String> options=new HashMap<>();options.put("blog_name","预览博客");options.put("blog_url","/");
        ArticleCustom article=new ArticleCustom();article.setArticleTitle("预览文章");article.setArticleSummary("正文预览");
        context.setVariable("title","预览文章");context.setVariable("keywords","");context.setVariable("options",options);context.setVariable("blogTheme",theme);context.setVariable("article",article);
        return engine.process("<!DOCTYPE html><html xmlns:th=\"http://www.thymeleaf.org\" xmlns:thSys=\"\"><head>"+head.replace('\n',' ').replace('\r',' ')+"</head><body></body></html>",context);
    }

    private String resource(String path) throws IOException {
        try(InputStream in=getClass().getClassLoader().getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull(); ByteArrayOutputStream out=new ByteArrayOutputStream(); byte[] buffer=new byte[8192]; int n;
            while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            return new String(out.toByteArray(),StandardCharsets.UTF_8).replace("\r\n","\n");
        }
    }
}
