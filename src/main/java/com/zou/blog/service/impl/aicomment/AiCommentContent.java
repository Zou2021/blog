package com.zou.blog.service.impl.aicomment;

import com.zou.blog.service.CommentImageDataUrlResolver;
import com.zou.blog.util.CommentContentHtml;
import com.zou.blog.util.DogetuStickerUrl;
import com.zou.blog.util.TextUtils;
import org.jsoup.Jsoup;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 评论 AI 用到的文本处理：把评论 HTML 转成给模型看的文字、把 [:表情:] 转回图片、从长文章里挑与评论相关的段落。
 * 2026-10-09 从 AiCommentServiceImpl 拆出（逻辑未改）。
 */
public final class AiCommentContent {

    private static final int MAX_ARTICLE_CONTEXT_CHARS = 4000;
    private static final int ARTICLE_CHUNK_SIZE = 700;
    private static final int ARTICLE_CHUNK_OVERLAP = 120;
    private static final Pattern HTML_IMAGE_SOURCE_PATTERN = Pattern.compile(
            "<img[^>]+src=(?:\"([^\"]+)\"|'([^']+)')[^>]*>",
            Pattern.CASE_INSENSITIVE);

    private AiCommentContent() {
    }

    public static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    public static String escapeXml(String value) {
        return nullToEmpty(value)
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    public static boolean containsAny(String content, String... values) {
        for (String value : values) {
            if (content.contains(value)) {
                return true;
            }
        }
        return false;
    }

    /** 汉字 / 字母数字的两字组，用来粗略衡量两段文字的相关度。 */
    public static Set<String> extractHanBigrams(String content) {
        Set<String> result = new HashSet<>();
        String value = nullToEmpty(content)
                .replaceAll("[^\\p{IsHan}A-Za-z0-9+#]", "")
                .toLowerCase(Locale.ROOT);
        for (int i = 0; i + 1 < value.length(); i++) {
            result.add(value.substring(i, i + 2));
        }
        return result;
    }

    /**
     * 将表情标记 [:表情名:] 转换为HTML图片标签
     */
    public static String convertEmojisToHtml(String content) {
        if (content == null || content.isEmpty()) {
            return "";
        }

        // 匹配 [:表情名:] 格式的表情标记
        Pattern pattern = Pattern.compile("\\[:([a-zA-Z0-9_@-]+):\\]");
        Matcher matcher = pattern.matcher(content);
        StringBuffer sb = new StringBuffer();

        while (matcher.find()) {
            String emojiName = matcher.group(1);
            // 转换为HTML图片标签
            matcher.appendReplacement(sb,
                    "<img src=\"/static/img/emoji/" + emojiName + ".png\" " +
                            "alt=\"" + emojiName + "\" " +
                            "style=\"display: inline-block; width: 32px; height: 32px; vertical-align: middle; margin: 0 3px;\">");
        }
        matcher.appendTail(sb);

        return sb.toString();
    }

    /**
     * 清理HTML内容，将表情图片标签转换为描述性文本，便于AI理解
     *
     * @param availableEmojis 站内现有的表情名（不在其中的 [:名字:] 原样保留）
     */
    public static String cleanHtmlForAi(String content, Set<String> availableEmojis) {
        if (content == null || content.isEmpty()) {
            return "";
        }

        Matcher trustedImageMatcher = HTML_IMAGE_SOURCE_PATTERN.matcher(content);
        StringBuffer trustedImageSb = new StringBuffer();
        while (trustedImageMatcher.find()) {
            String imageUrl = trustedImageMatcher.group(1) != null
                    ? trustedImageMatcher.group(1)
                    : trustedImageMatcher.group(2);
            String trustedUrl = CommentImageDataUrlResolver.canonicalTrustedImageUrl(imageUrl);
            String replacement = trustedUrl != null
                    ? "[评论图片:" + trustedUrl + "]"
                    : trustedImageMatcher.group();
            trustedImageMatcher.appendReplacement(
                    trustedImageSb,
                    Matcher.quoteReplacement(replacement));
        }
        trustedImageMatcher.appendTail(trustedImageSb);
        content = trustedImageSb.toString();

        // 1. 将表情图片标签转换为图片URL，让AI通过图片理解表情含义
        // 匹配 <img src=".../emoji/表情名.png" ...> 格式的标签
        Pattern emojiPattern = Pattern.compile("<img[^>]+src=\"[^\"]*/emoji/([a-zA-Z0-9_@-]+)\\.png\"[^>]*>");
        Matcher emojiMatcher = emojiPattern.matcher(content);
        StringBuffer sb = new StringBuffer();
        while (emojiMatcher.find()) {
            String emojiName = emojiMatcher.group(1);
            // 转换为图片URL，让AI能看到表情图片
            String emojiImageUrl = "/static/img/emoji/" + emojiName + ".png";
            emojiMatcher.appendReplacement(sb, "[表情图片:" + emojiImageUrl + "]");
        }
        emojiMatcher.appendTail(sb);
        content = sb.toString();

        // 2. 将用户输入的表情标记 [:表情名:] 转换为图片URL，供AI理解表情含义
        Pattern userEmojiPattern = Pattern.compile("\\[:([a-zA-Z0-9_@-]+):\\]");
        Matcher userEmojiMatcher = userEmojiPattern.matcher(content);
        StringBuffer userEmojiSb = new StringBuffer();
        while (userEmojiMatcher.find()) {
            String emojiName = userEmojiMatcher.group(1);
            if (availableEmojis.contains(emojiName)) {
                // 存在的表情，转换为图片URL，让AI能看到表情图片
                String emojiImageUrl = "/static/img/emoji/" + emojiName + ".png";
                userEmojiMatcher.appendReplacement(userEmojiSb, "[表情图片:" + emojiImageUrl + "]");
            } else {
                // 不存在的表情，保留原样
                userEmojiMatcher.appendReplacement(userEmojiSb, Matcher.quoteReplacement(userEmojiMatcher.group(0)));
            }
        }
        userEmojiMatcher.appendTail(userEmojiSb);
        content = userEmojiSb.toString();

        content = DogetuStickerUrl.replaceTokens(content, url -> "[表情图片:" + url + "]");

        // 3. 移除其他HTML标签，但保留换行
        content = content.replaceAll("<br\\s*/?>", "\n");
        content = content.replaceAll("<p>", "");
        content = content.replaceAll("</p>", "\n");
        content = content.replaceAll("<[^>]+>", "");

        // 4. 解码HTML实体
        content = CommentContentHtml.decodeEntitiesRecursively(content);

        // 5. 清理多余空白
        content = content.replaceAll("\\n\\s*\\n", "\n\n").trim();

        return content;
    }

    public static String cleanArticleText(String articleContent) {
        if (TextUtils.isBlank(articleContent)) {
            return "";
        }
        String text = Jsoup.parse(articleContent).text();
        text = CommentContentHtml.decodeEntitiesRecursively(text);
        return text.replaceAll("\\s+", " ").trim();
    }

    /**
     * 文章太长时按 700 字一段（重叠 120 字）切开，挑出和评论共有两字组最多的至多 5 段（合计不超过 4000 字），按原文顺序拼回。
     */
    public static String selectRelevantArticleContent(
            String articleContent, String commentContent) {
        String text = cleanArticleText(articleContent);
        if (text.length() <= MAX_ARTICLE_CONTEXT_CHARS) {
            return text;
        }

        Set<String> queryBigrams = extractHanBigrams(commentContent);
        List<ArticleChunk> chunks = new ArrayList<>();
        int step = ARTICLE_CHUNK_SIZE - ARTICLE_CHUNK_OVERLAP;
        for (int start = 0; start < text.length(); start += step) {
            int end = Math.min(text.length(), start + ARTICLE_CHUNK_SIZE);
            String chunkText = text.substring(start, end);
            int score = 0;
            Set<String> chunkBigrams = extractHanBigrams(chunkText);
            for (String bigram : queryBigrams) {
                if (chunkBigrams.contains(bigram)) {
                    score++;
                }
            }
            chunks.add(new ArticleChunk(start, chunkText, score));
            if (end == text.length()) {
                break;
            }
        }

        chunks.sort(Comparator
                .comparingInt((ArticleChunk chunk) -> chunk.score)
                .reversed()
                .thenComparingInt(chunk -> chunk.start));
        List<ArticleChunk> selected = new ArrayList<>();
        int selectedLength = 0;
        for (ArticleChunk chunk : chunks) {
            if (selected.size() >= 5
                    || selectedLength + chunk.text.length()
                    > MAX_ARTICLE_CONTEXT_CHARS) {
                continue;
            }
            selected.add(chunk);
            selectedLength += chunk.text.length();
        }
        if (selected.isEmpty()) {
            return text.substring(0, MAX_ARTICLE_CONTEXT_CHARS) + "……";
        }
        selected.sort(Comparator.comparingInt(chunk -> chunk.start));
        StringBuilder result = new StringBuilder();
        for (ArticleChunk chunk : selected) {
            if (result.length() > 0) {
                result.append("\n……\n");
            }
            result.append(chunk.text);
        }
        return result.toString();
    }

    private static final class ArticleChunk {
        private final int start;
        private final String text;
        private final int score;

        private ArticleChunk(int start, String text, int score) {
            this.start = start;
            this.text = text;
            this.score = score;
        }
    }
}
