package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 文章助手的 markdown 渲染必须随 jar 分发。
 *
 * <p>post.html 的 markdownToHtml() 在 marked 缺失时会静默回退成
 * escapeHtml + &lt;br&gt;：页面照常出字，只是 markdown 不再成型，控制台之外没有任何
 * 迹象。同一处的代码高亮同样依赖 hljs 主题样式。这些资源一旦挂在第三方 CDN 上，
 * CDN 抖动就等价于“助手回复的 markdown 没渲染”。
 *
 * <p>顺带钉死 cdn.bootcss.com：该域名早已被 BootCDN 弃用（现用 cdn.bootcdn.net），
 * 且历史上出现过注入事件，不应再出现在模板里。
 */
class FrontendAssetLocalityContractTest {

    @Test
    void articleAssistantMarkdownRendererShipsWithTheJar() throws IOException {
        String post = TemplateResources.read("templates/themes/pinghsu/post.html");

        assertThat(post).contains("@{/js/marked.min.js}");
        assertThat(post).contains("@{/css/hljs/atom-one-dark.min.css}");
        assertThat(post).doesNotContain("cdn.bootcdn.net/ajax/libs/marked");
        assertThat(post).doesNotContain("cdn.bootcdn.net/ajax/libs/highlight.js");

        assertThat(resource("static/js/marked.min.js")).contains("marked");
        assertThat(resource("static/css/hljs/atom-one-dark.min.css")).contains(".hljs");
        assertThat(resource("static/css/hljs/github.min.css")).contains(".hljs");
    }

    @Test
    void themeHeaderUsesThePackagedHighlightTheme() throws IOException {
        String header = resource("templates/themes/pinghsu/header.html");

        assertThat(header).contains("@{/css/hljs/github.min.css}");
        assertThat(header).doesNotContain("cdn.bootcdn.net/ajax/libs/highlight.js");
    }

    @Test
    void abandonedBootcssHostIsGoneFromEveryTemplate() throws IOException {
        for (String template : new String[]{
                "templates/error/400.html",
                "templates/themes/pinghsu/header.html",
                "templates/themes/pinghsu/post.html"}) {
            assertThat(resource(template)).as("%s 不再引用 cdn.bootcss.com", template)
                    .doesNotContain("cdn.bootcss.com");
        }
    }

    @Test
    void errorPageReusesAssetsAlreadyShippedByTheBlog() throws IOException {
        String layout = resource("templates/error/layout.html");
        // 错误页不再为了背景和图标加载 jQuery、动画库或第三方请求。
        assertThat(resource("templates/error/400.html")).contains("error/layout :: head");
        assertThat(layout).contains("@{/css/extracted/error-404.css}", "@{/js/error-404.js}")
                .doesNotContain("jquery", "animate.min.css", "https://");
        assertThat(resource("static/css/extracted/error-404.css")).isNotEmpty();
    }

    @Test
    void semanticUiIsSelfHostedAndKeepsTheSiteReset() throws IOException {
        String header = resource("templates/themes/pinghsu/header.html");

        // unpkg 上的完整包 564 KB，且是渲染阻塞的第三方请求
        assertThat(header).doesNotContain("unpkg.com/semantic-ui");
        assertThat(header).contains("@{/css/semantic-subset.css}");

        String subset = resource("static/css/semantic-subset.css");
        // 这个文件不只是组件样式：它带着 normalize 和站点重置，
        // html{font-size:14px} 是整站 rem 的基准，删了会让所有 rem 尺寸放大 14%
        assertThat(subset).contains("html{font-size:14px}");
        assertThat(subset).contains(".ui.button{");
        assertThat(subset).contains(".ui.input{");
        // 图标改用自托管的 FA 4.7.0，不再需要 Semantic 的两个图标字体
        assertThat(subset).doesNotContain("@font-face{");   // 文件头注释里提到了它，所以匹配真正的 at-rule
        assertThat(subset).doesNotContain("font-family:Icons");
        // Semantic 开头那条 @import 拉的是 Lato，阻塞渲染、国内基本不可达，
        // 而实测页面上用到 Lato 的元素是 0 个
        assertThat(subset).doesNotContain("@import url(");
    }

    @Test
    void onlyOneFontAwesome6IsLoaded() throws IOException {
        String header = resource("templates/themes/pinghsu/header.html");
        String footer = resource("templates/themes/pinghsu/footer.html");

        // 原先 header 引 6.0.0、footer 又引 6.4.0，每页都要下两个版本；
        // 现在两者都没了——FA6 与 FA4 合并成自托管子集，见 FontAwesomeSubsetContractTest
        assertThat(header).doesNotContain("font-awesome/6.0.0");
        assertThat(footer).doesNotContain("font-awesome/6");
        assertThat(header).doesNotContain("bootcdn");
    }

    @Test
    void mermaidLoadsOnlyOnPagesThatActuallyHaveDiagrams() throws IOException {
        String js = resource("static/js/article-mermaid.js");

        // 顶层 import 会让模块一执行就下载 mermaid（233 KB / 27 个请求），
        // 而 497 篇文章里只有 33 篇有图
        assertThat(js).doesNotContain("import mermaid from");
        assertThat(js).contains("function loadMermaid()");
        assertThat(js).contains("function hasMermaidWork(");
        // 版本必须钉死：mermaid@11 会解析成当时最新的 11.x
        assertThat(js).contains("mermaid@11.17.2/dist/mermaid.esm.min.mjs");
    }

    @Test
    void staticAssetsAreVersionedByContentHashRatherThanHandWrittenDates() throws IOException {
        String config = resource("blog.yml");

        // chain 要开着（ResourceUrlEncodingFilter 靠它注册），
        // 但版本策略挂在代码里而不是 yml——add-mappings 已关，yml 里配了是空转
        assertThat(config).contains("chain:");
        assertThat(config).contains("add-mappings: false");
        assertThat(config).doesNotContain("addContentVersionStrategy");

        // 手写的 (v=日期串) 一旦忘了改，浏览器就继续用旧文件——2026-09-11 出过一次。
        // 只管 /css 与 /js：它们走内容哈希；/fonts 不在哈希范围内（nginx 又是一年
        // immutable），那边反而必须手写版本号，见 FontSubsetContractTest。
        Pattern handWritten = Pattern.compile("@\\{/(?:css|js)/[^}]*\\(v=20");
        for (String template : new String[]{
                "templates/themes/pinghsu/header.html",
                "templates/themes/pinghsu/post.html",
                "templates/themes/pinghsu/links.html",
                "templates/themes/pinghsu/footer.html"}) {
            assertThat(handWritten.matcher(resource(template)).find())
                    .as("%s 的 /css 或 /js 引用不应再手写版本号", template).isFalse();
        }
    }

    private String resource(String path) throws IOException {
        InputStream input = getClass().getClassLoader().getResourceAsStream(path);
        assertThat(input).as("classpath resource %s", path).isNotNull();
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = stream.read(buffer)) != -1) {
                output.write(buffer, 0, length);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
