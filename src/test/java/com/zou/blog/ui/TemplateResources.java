package com.zou.blog.ui;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Loads the template and extracted assets it actually links, excluding JavaScript string literals. */
public final class TemplateResources {
    private TemplateResources() { }

    /** 原来写在模板里的页面脚本（2026-10-09 前在 /js/extracted/ 下按编号命名），按引用处放回去，契约测试照旧按页面顺序检查。 */
    private static final Pattern PAGE_SCRIPT = Pattern.compile(
            "<script th:src=\"@\\{(/js/(?:article-(?:toc|reward|share|reading-progress|mobile-header|copyright-tooltip|code-blocks|ai-chat|speed-dial)"
                    + "|comment-(?:config-post|config-guestbook|page-jump|collapse)|archive-years|back-to-top|site-header|home"
                    + "|guestbook-(?:video|danmaku)|love-timer|daily-quote)\\.js)(?:\\([^}]*\\))?}\"(?: type=\"module\")?></script>");

    public static String read(String path) throws IOException {
        String source = inlineExtractedScripts(expandFragments(raw(path), 0));
        StringBuilder result = new StringBuilder(source);
        for (Element element : Jsoup.parse(source).select("link[th:href], script[th:src]")) {
            String location = element.hasAttr("th:href") ? element.attr("th:href") : element.attr("th:src");
            Matcher match = Pattern.compile("@\\{(/(?:css/extracted/|js/comment-(?!config-|page-jump|collapse))[^()}?]+)").matcher(location);
            if (match.find()) {
                result.append('\n').append(raw("static" + match.group(1)));
            }
        }
        return result.toString();
    }

    /** 共用片段（components/*.html 里的 th:fragment）按引用处原样展开：旧主题和新主题的脚本清单现在都写在片段里。 */
    private static final Pattern FRAGMENT_REF = Pattern.compile(
            "<(th:block|div)\\s+th:replace=\"~\\{(components/[\\w-]+)\\s*::\\s*([\\w-]+)[^\"]*\"\\s*>\\s*</\\1>");

    private static String expandFragments(String source, int depth) throws IOException {
        if (depth > 5) return source;
        Matcher match = FRAGMENT_REF.matcher(source);
        StringBuffer result = new StringBuffer();
        while (match.find()) {
            String fragment = fragment(raw("templates/" + match.group(2) + ".html"), match.group(3));
            String replacement = fragment == null ? match.group() : expandFragments(fragment, depth + 1);
            match.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        match.appendTail(result);
        return result.toString();
    }

    private static String fragment(String component, String name) {
        Matcher start = Pattern.compile("<([\\w:-]+)[^>]*\\sth:fragment=\"" + Pattern.quote(name) + "(?:\\(|\")").matcher(component);
        if (!start.find()) return null;
        String tag = start.group(1);
        Matcher tags = Pattern.compile("<" + Pattern.quote(tag) + "[\\s>]|</" + Pattern.quote(tag) + ">").matcher(component);
        int depth = 0;
        int from = start.start();
        tags.region(from, component.length());
        while (tags.find()) {
            depth += tags.group().startsWith("</") ? -1 : 1;
            if (depth == 0) return component.substring(from, tags.end());
        }
        return null;
    }

    private static String inlineExtractedScripts(String source) throws IOException {
        Matcher match = PAGE_SCRIPT.matcher(source);
        StringBuffer result = new StringBuffer();
        while (match.find()) {
            String script = raw("static" + match.group(1));
            match.appendReplacement(result, Matcher.quoteReplacement("<script>" + script + "</script>"));
        }
        match.appendTail(result);
        return result.toString();
    }

    private static String raw(String path) throws IOException {
        InputStream input = TemplateResources.class.getClassLoader().getResourceAsStream(path);
        if (input == null) throw new IOException("Missing linked resource: " + path);
        try (InputStream stream = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = stream.read(buffer)) != -1) out.write(buffer, 0, length);
            return new String(out.toByteArray(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }
}
