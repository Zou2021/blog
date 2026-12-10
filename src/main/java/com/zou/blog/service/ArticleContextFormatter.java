package com.zou.blog.service;

import com.zou.blog.model.domain.ArticleCustom;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeTraversor;
import org.jsoup.select.NodeVisitor;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Converts stored article content into a complete structure-preserving text context.
 */
@Component
public class ArticleContextFormatter {

    public String format(ArticleCustom article) {
        if (article == null) {
            return "";
        }
        String markdown = article.getArticleContentMd();
        if (markdown != null && !markdown.trim().isEmpty()) {
            return normalize(markdown);
        }
        return formatHtml(article.getArticleContent());
    }

    String formatHtml(String html) {
        if (html == null || html.trim().isEmpty()) {
            return "";
        }

        Element body = Jsoup.parseBodyFragment(html).body();
        body.select("script,style,noscript,template").remove();
        StringBuilder output = new StringBuilder(Math.max(256, html.length()));

        NodeTraversor.traverse(new NodeVisitor() {
            private int preDepth;

            @Override
            public void head(Node node, int depth) {
                if (node instanceof TextNode) {
                    TextNode textNode = (TextNode) node;
                    appendText(output, preDepth > 0 ? textNode.getWholeText() : textNode.text(), preDepth > 0);
                    return;
                }
                if (!(node instanceof Element)) {
                    return;
                }

                Element element = (Element) node;
                String tag = element.normalName().toLowerCase(Locale.ROOT);
                if (isHeading(tag)) {
                    appendBreak(output, 2);
                    int level = tag.charAt(1) - '0';
                    for (int i = 0; i < level; i++) {
                        output.append('#');
                    }
                    output.append(' ');
                } else if ("p".equals(tag) || "div".equals(tag) || "section".equals(tag)
                        || "article".equals(tag) || "tr".equals(tag)) {
                    appendBreak(output, 1);
                } else if ("br".equals(tag)) {
                    appendBreak(output, 1);
                } else if ("li".equals(tag)) {
                    appendBreak(output, 1);
                    output.append("- ");
                } else if ("blockquote".equals(tag)) {
                    appendBreak(output, 1);
                    output.append("> ");
                } else if ("pre".equals(tag)) {
                    appendBreak(output, 2);
                    output.append("~~~");
                    String language = codeLanguage(element);
                    if (!language.isEmpty()) {
                        output.append(language);
                    }
                    output.append('\n');
                    preDepth++;
                } else if ("code".equals(tag) && preDepth == 0) {
                    output.append('`');
                } else if ("th".equals(tag) || "td".equals(tag)) {
                    if (hasPreviousTableCell(element)) {
                        output.append(" | ");
                    }
                } else if ("img".equals(tag)) {
                    String alt = element.attr("alt").trim();
                    if (!alt.isEmpty()) {
                        output.append("[图片：").append(alt).append(']');
                    }
                }
            }

            @Override
            public void tail(Node node, int depth) {
                if (!(node instanceof Element)) {
                    return;
                }
                String tag = ((Element) node).normalName().toLowerCase(Locale.ROOT);
                if ("pre".equals(tag)) {
                    preDepth = Math.max(0, preDepth - 1);
                    appendBreak(output, 1);
                    output.append("~~~");
                    appendBreak(output, 2);
                } else if ("code".equals(tag) && preDepth == 0) {
                    output.append('`');
                } else if (isHeading(tag) || "p".equals(tag) || "li".equals(tag)
                        || "blockquote".equals(tag) || "tr".equals(tag)) {
                    appendBreak(output, isHeading(tag) ? 2 : 1);
                }
            }
        }, body);

        return normalize(output.toString());
    }

    private static void appendText(StringBuilder output, String text, boolean preserveWhitespace) {
        if (text == null || text.isEmpty()) {
            return;
        }
        String value = preserveWhitespace ? text : text.replaceAll("\\s+", " ");
        if (value.trim().isEmpty() && !preserveWhitespace) {
            return;
        }
        if (!preserveWhitespace && output.length() > 0 && needsSpace(output, value)) {
            output.append(' ');
        }
        output.append(value);
    }

    private static boolean needsSpace(StringBuilder output, String value) {
        char previous = output.charAt(output.length() - 1);
        char next = value.charAt(0);
        return previous != '\n' && !Character.isWhitespace(previous)
                && !Character.isWhitespace(next) && previous != '`' && next != '`';
    }

    private static void appendBreak(StringBuilder output, int count) {
        int existing = 0;
        for (int i = output.length() - 1; i >= 0 && output.charAt(i) == '\n'; i--) {
            existing++;
        }
        for (int i = existing; i < count; i++) {
            output.append('\n');
        }
    }

    private static boolean isHeading(String tag) {
        return tag.length() == 2 && tag.charAt(0) == 'h'
                && tag.charAt(1) >= '1' && tag.charAt(1) <= '6';
    }

    private static boolean hasPreviousTableCell(Element element) {
        Element previous = element.previousElementSibling();
        return previous != null && ("td".equals(previous.normalName()) || "th".equals(previous.normalName()));
    }

    private static String codeLanguage(Element pre) {
        Element code = pre.selectFirst("code");
        if (code == null) {
            return "";
        }
        for (String className : code.classNames()) {
            if (className.startsWith("language-") && className.length() > "language-".length()) {
                return className.substring("language-".length());
            }
        }
        return "";
    }

    private static String normalize(String value) {
        return value.replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[ \\t]+\\n", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }
}
