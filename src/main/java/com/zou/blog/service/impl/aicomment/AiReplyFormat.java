package com.zou.blog.service.impl.aicomment;

import org.springframework.web.util.HtmlUtils;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small fenced code blocks are escaped server-side; model HTML is never rendered. */
public final class AiReplyFormat {
    private static final Pattern BLOCK = Pattern.compile("(?m)^```[a-zA-Z0-9_+.-]{0,24}[ \\t]*\\n([\\s\\S]*?)\\n```[ \\t]*(?:\\n|$)");
    private static final Pattern GENERATED_IMAGE_END = Pattern.compile(
            "(?is)(<img\\b[^>]*\\balt\\s*=\\s*([\"'])AI生成的图片\\2[^>]*>)(?:\\s|<br\\s*/?>)*$");
    private AiReplyFormat() { }
    public static String safeModelReply(String value) { return value.contains("```") ? value : HtmlUtils.htmlEscape(value); }
    public static String prose(String value) { return BLOCK.matcher(value).replaceAll(""); }
    public static String withDisclaimer(String value) {
        String html = render(value);
        Matcher image = GENERATED_IMAGE_END.matcher(html);
        // Images already render as blocks. An extra break creates an empty text line.
        if (image.find()) html = html.substring(0, image.end(1));
        else html += "<br/>";
        return html + "<span style='color: #999; font-size: 11px;'>以上回复由AI自动生成</span>";
    }
    public static String render(String value) {
        if (!value.contains("```")) return AiCommentContent.convertEmojisToHtml(value.replace("\n", "<br/>"));
        Matcher matcher = BLOCK.matcher(value);
        StringBuilder html = new StringBuilder(); int end = 0;
        while (matcher.find()) {
            html.append(AiCommentContent.convertEmojisToHtml(HtmlUtils.htmlEscape(value.substring(end, matcher.start())).replace("\n", "<br/>")));
            html.append("<pre><code>").append(HtmlUtils.htmlEscape(matcher.group(1))).append("</code></pre>");
            end = matcher.end();
        }
        return html.append(AiCommentContent.convertEmojisToHtml(HtmlUtils.htmlEscape(value.substring(end)).replace("\n", "<br/>"))).toString();
    }
}
