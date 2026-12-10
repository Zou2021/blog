package com.zou.blog.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 评论里的外链（2026-10-06）：除了表情包、评论框上传的图片和本站自己的链接，评论里出现的网址一律审核直接拒绝。
 * 以前靠模型看到网址文字、按提示词里「用户自行插入的外部链接」去拒，不是硬规则。
 *
 * <p>评论入库时标签被转义（&amp;lt;img src=&amp;quot;…&amp;quot;&amp;gt;），先解码再找；只认带 http(s):// 或 www. 开头的网址，
 * 「Vue.js」「spring.io」这类不带前缀的写法不算（误伤太多），这部分仍由 AI 审核按提示词判断。</p>
 */
public final class CommentExternalLinks {

    /** 允许出现的主机：本站、站内图床（评论框上传的照片在 niu 的 comment-img/，早期的在 assets.example.com）、表情包站。 */
    private static final Set<String> ALLOWED_HOSTS =
            Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
                    "www.dogetu.com")));
    private static final Pattern LINK_PATTERN = Pattern.compile(
            "(?i)(?:\\b(?:https?|ftp)://|\\bwww\\.)[^\\s<>\"'`，。；！？、（）【】《》「」]+");
    private static final Pattern HOST_PATTERN = Pattern.compile(
            "(?i)^(?:(?:https?|ftp)://)?(?:[^@/?#]*@)?([^/:?#\\\\]+)");

    private CommentExternalLinks() {
    }

    /** 评论里不允许的外链（按出现顺序去重）；没有就返回空列表。 */
    public static List<String> find(String rawContent) {
        if (rawContent == null || rawContent.trim().isEmpty()) {
            return Collections.emptyList();
        }
        String decoded = CommentContentHtml.decodeEntitiesRecursively(rawContent);
        Matcher matcher = LINK_PATTERN.matcher(decoded);
        Set<String> links = new LinkedHashSet<>();
        while (matcher.find()) {
            String link = matcher.group();
            if (!isAllowed(link)) {
                links.add(link);
            }
        }
        return new ArrayList<>(links);
    }

    static boolean isAllowed(String link) {
        Matcher host = HOST_PATTERN.matcher(link);
        if (!host.find()) {
            return false;
        }
        String name = host.group(1).toLowerCase(Locale.ROOT);
        while (name.endsWith(".")) {
            name = name.substring(0, name.length() - 1);
        }
        return ALLOWED_HOSTS.contains(name) || BlogIdentity.isSiteHost(name) || BlogIdentity.isMediaHost(name);
    }
}
