package com.zou.blog.service.impl.aicomment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.util.AiReplyEmojiPolicy;
import com.zou.blog.util.TextUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.zou.blog.service.impl.aicomment.AiCommentContent.containsAny;
import static com.zou.blog.service.impl.aicomment.AiCommentContent.extractHanBigrams;
import static com.zou.blog.service.impl.aicomment.AiCommentContent.nullToEmpty;

/**
 * 模型返回的 AI 回复：评论分类、解析 {"reply":…,"emojis":[…]}、硬校验、拼成最终正文、质量打分。
 * 2026-10-09 从 AiCommentServiceImpl 拆出（逻辑未改）。
 */
public final class AiReplyDraft {

    private static final Pattern CUSTOM_EMOJI_PATTERN =
            Pattern.compile("\\[:([a-zA-Z0-9_@-]+):\\]");
    private static final Pattern HTML_TAG_PATTERN =
            Pattern.compile("<[^>]+>");
    /**
     * 模型偶尔不按单个 JSON 对象回，而是「正文 + 末尾一段 {"emojis":[...]}」——开头不是 { 会被当成纯文本，
     * 那一段就原样发进了评论（2026-10-01 线上）。正文里混进的这类片段剥掉，里面的表情名照常取出来。
     */
    private static final Pattern EMBEDDED_EMOJI_JSON_PATTERN =
            Pattern.compile("\\{\\s*\"emojis\"\\s*:\\s*\\[([^\\[\\]]*)\\]\\s*\\}");
    private static final Pattern QUOTED_NAME_PATTERN =
            Pattern.compile("\"([^\"]*)\"");

    private AiReplyDraft() {
    }

    public enum Category {
        PURE_EMOJI(
                "纯表情或斗图",
                "简短回应对方表达的情绪，不要为凑字数写成长段。"),
        PRAISE_OR_THANKS(
                "感谢或认可",
                "仅感谢或认可时通常用2-20字自然回应即可，不重复讲解对方已经看懂的文章内容，不追加追问。"),
        QUESTION(
                "问题",
                "优先直接回答问题；代码通常只给不超过12行的关键片段，只有明确要求完整可运行示例时才给完整类。上下文不足时明确缺少什么信息并追问。"),
        CORRECTION(
                "纠错",
                "指出能从资料确认的具体问题和依据；信息不足时说明缺少哪一项，避免推测或承诺后续核实。"),
        NEGATIVE_FEEDBACK(
                "负面反馈",
                "保持冷静和尊重，回应具体问题，不阴阳怪气，也不强行幽默。"),
        CASUAL(
                "普通交流",
                "自然接住话题，尽量给出与文章或评论相关的具体回应。"),
        ;

        final String label;
        final String guidance;

        Category(String label, String guidance) {
            this.label = label;
            this.guidance = guidance;
        }
    }

    public static final class Payload {
        final String reply;
        final List<String> emojis;
        final String parseError;

        private Payload(String reply, List<String> emojis, String parseError) {
            this.reply = reply;
            this.emojis = emojis;
            this.parseError = parseError;
        }
    }

    public static final class Validation {
        private final boolean valid;
        private final String message;

        private Validation(boolean valid, String message) {
            this.valid = valid;
            this.message = message;
        }

        private static Validation valid() {
            return new Validation(true, "");
        }

        private static Validation invalid(String message) {
            return new Validation(false, message);
        }

        public boolean isValid() {
            return valid;
        }

        public String getMessage() {
            return message;
        }
    }

    public static Category classify(String content) {
        String value = nullToEmpty(content).trim();
        String withoutVisualMarkers = value
                .replaceAll("\\[[^\\]]*(?:表情|图片)[^\\]]*\\]", "")
                .replaceAll("[\\p{Punct}\\s，。！？、；：]+", "");
        if (withoutVisualMarkers.isEmpty()) {
            return value.contains("[评论图片:") ? Category.CASUAL : Category.PURE_EMOJI;
        }
        if (containsAny(value,
                "写错", "有误", "不对", "错误", "bug", "BUG",
                "笔误", "应该是", "是不是反了")) {
            return Category.CORRECTION;
        }
        if (containsAny(value,
                "不喜欢", "失望", "没用", "看不懂", "太差",
                "有问题", "不合理", "不满意")) {
            return Category.NEGATIVE_FEEDBACK;
        }
        if (value.contains("?") || value.contains("？")
                || containsAny(value,
                "为什么", "怎么", "如何", "能否", "可不可以",
                "请问", "是什么", "怎么办")) {
            return Category.QUESTION;
        }
        if (containsAny(value,
                "谢谢", "感谢", "不错", "很棒", "有用", "受益",
                "学会", "收藏", "支持", "赞")) {
            return Category.PRAISE_OR_THANKS;
        }
        return Category.CASUAL;
    }

    public static Payload parse(String response, ObjectMapper objectMapper) {
        String normalized = nullToEmpty(response).trim();
        if (normalized.startsWith("```")) {
            normalized = normalized.replaceFirst(
                    "^```(?:json)?\\s*", "");
            normalized = normalized.replaceFirst("\\s*```$", "");
        }

        String reply = normalized;
        List<String> emojis = new ArrayList<>();
        String parseError = null;
        boolean jsonLike = normalized.startsWith("{");
        try {
            JsonNode root = objectMapper.readTree(normalized);
            if (root.isObject() && root.has("reply")) {
                reply = root.path("reply").asText("");
                JsonNode emojiNode = root.path("emojis");
                if (emojiNode.isArray()) {
                    for (JsonNode item : emojiNode) {
                        if (item.isTextual()) {
                            emojis.add(item.asText());
                        } else {
                            parseError = "emojis字段只能包含字符串";
                        }
                    }
                } else if (!emojiNode.isMissingNode()
                        && !emojiNode.isNull()) {
                    parseError = "emojis字段必须是数组";
                }
            } else if (jsonLike) {
                parseError = "JSON响应缺少reply字段";
            }
        } catch (Exception ignored) {
            // 兼容不支持严格JSON输出的旧模型，后续仍执行相同的硬校验。
            if (jsonLike) {
                parseError = "JSON响应格式损坏";
            }
        }

        // A JSON or emoji marker inside a fenced code example is literal code,
        // not a legacy provider envelope to strip out of the answer.
        if (reply.contains("```")) {
            return new Payload(cleanReplyContent(reply), new ArrayList<>(new LinkedHashSet<>(emojis)), parseError);
        }
        Matcher embeddedJson = EMBEDDED_EMOJI_JSON_PATTERN.matcher(reply);
        StringBuffer replyWithoutJson = new StringBuffer();
        while (embeddedJson.find()) {
            Matcher names = QUOTED_NAME_PATTERN.matcher(embeddedJson.group(1));
            while (names.find()) {
                emojis.add(names.group(1));
            }
            embeddedJson.appendReplacement(replyWithoutJson, "");
        }
        embeddedJson.appendTail(replyWithoutJson);
        reply = replyWithoutJson.toString();

        Matcher markerMatcher = CUSTOM_EMOJI_PATTERN.matcher(reply);
        StringBuffer replyWithoutMarkers = new StringBuffer();
        while (markerMatcher.find()) {
            emojis.add(markerMatcher.group(1));
            markerMatcher.appendReplacement(replyWithoutMarkers, "");
        }
        markerMatcher.appendTail(replyWithoutMarkers);

        LinkedHashSet<String> uniqueEmojis = new LinkedHashSet<>(emojis);
        return new Payload(
                cleanReplyContent(replyWithoutMarkers.toString()),
                new ArrayList<>(uniqueEmojis),
                parseError);
    }

    public static Validation validate(
            Payload payload,
            Set<String> availableEmojis,
            Set<String> readerEmojis,
            Category category) {
        String reply = payload.reply;
        if (!TextUtils.isBlank(payload.parseError)) {
            return Validation.invalid(payload.parseError);
        }
        if (TextUtils.isBlank(reply)) {
            return Validation.invalid("reply字段为空");
        }
        int minimum = isDetailed(category) ? 8 : 2;
        int maximum = isDetailed(category) ? 1200 : category == Category.PURE_EMOJI ? 30
                : category == Category.PRAISE_OR_THANKS ? 80 : 240;
        if (reply.length() < minimum || reply.length() > maximum)
            return Validation.invalid("回复长度应在" + minimum + "到" + maximum + "个字符之间");
        String prose = AiReplyFormat.prose(reply);
        if (prose.contains("```") || (!isDetailed(category) && reply.contains("```")))
            return Validation.invalid("代码围栏必须完整且只用于技术解答");
        if (HTML_TAG_PATTERN.matcher(prose).find()) {
            return Validation.invalid("回复包含HTML标签");
        }
        if (prose.contains("[:")) {
            return Validation.invalid("reply字段包含不允许的标记");
        }
        if (containsAny(prose, "\"emojis\"", "\"reply\"", "{\"", "\"}")) {
            return Validation.invalid("正文里混进了JSON片段，只输出一个JSON对象，表情只写在emojis数组里");
        }
        if (containsUnicodeEmoji(reply) || containsEmoticon(reply)) {
            return Validation.invalid("回复包含Unicode Emoji或颜文字");
        }
        if (containsAny(prose, "系统提示", "system prompt", "以上规则", "内部规则")) {
            return Validation.invalid("回复暴露AI身份或内部提示信息");
        }
        if (hasInventedClaim(prose))
            return Validation.invalid("不能编造博主经历、工具执行结果或代博主承诺");
        String emojiValidationError = AiReplyEmojiPolicy.validateSelection(
                payload.emojis, availableEmojis, readerEmojis, 2);
        if (!TextUtils.isBlank(emojiValidationError)) {
            return Validation.invalid(emojiValidationError);
        }
        return Validation.valid();
    }

    /** 正文后面接上选中的表情标记 [:名字:]。 */
    public static String compose(Payload payload) {
        StringBuilder result = new StringBuilder(payload.reply);
        for (String emoji : payload.emojis) {
            if (result.length() > 0) {
                result.append(' ');
            }
            result.append("[:").append(emoji).append(":]");
        }
        return result.toString();
    }

    /**
     * 评估回复质量
     */
    public static double evaluateQuality(
            String reply,
            String originalComment,
            Category category) {
        String plainReply = CUSTOM_EMOJI_PATTERN.matcher(reply)
                .replaceAll("").trim();
        if (plainReply.equals(nullToEmpty(originalComment).replaceAll("[\\s，。！？!?]", ""))
                || normalized(plainReply).equals(normalized(originalComment))) return 0.15;
        if (plainReply.matches("(?s)^(?:感谢你的留言|谢谢你的留言|感谢支持|欢迎继续交流|很高兴帮助到你)[！!，,。\\s]*$")) return 0.2;
        double score = isDetailed(category) ? 0.42 : 0.62;

        int length = plainReply.length();
        if (length >= 20 && length <= 120) {
            score += 0.15;
        } else if (length >= 2 && length <= (isDetailed(category) ? 1200 : 240)) {
            score += 0.05;
        }

        if (containsAny(plainReply,
                "感谢你的留言", "谢谢你的留言", "欢迎继续交流",
                "感谢支持", "很高兴帮助到你")) {
            score -= 0.05;
        } else if (length >= 25) {
            score += 0.08;
        }

        Set<String> commentBigrams = extractHanBigrams(originalComment);
        Set<String> replyBigrams = extractHanBigrams(plainReply);
        int overlap = 0;
        for (String bigram : commentBigrams) {
            if (replyBigrams.contains(bigram)) {
                overlap++;
            }
        }
        if (overlap >= 2) {
            score += 0.08;
        } else if (overlap == 1) {
            score += 0.03;
        }

        if ((category == Category.QUESTION
                || category == Category.CORRECTION)
                && containsAny(plainReply,
                "因为", "主要", "可以", "建议", "需要", "确认",
                "核实", "确实")) {
            score += 0.05;
        }

        if (isDetailed(category) && (plainReply.contains("\n") || plainReply.contains("```"))) score += 0.12;
        if (isDetailed(category) && length >= 20 && !plainReply.matches("(?s).*(?:感谢你的留言|欢迎继续交流).*")) score += 0.08;
        return Math.max(0.0, Math.min(score, 1.0));
    }

    private static boolean hasInventedClaim(String prose) {
        for (String clause : prose.split("[，,。！？!?；;\\n]")) {
            if (clause.matches("(?s).*(?:不能|无法|不会|没法|没有|并非|不是)(?:(?:代替|代|替|帮|代表)博主)?(?:承诺|保证|确认|断言|说|确定).*(?:修复|修改|上线|部署|运行|测试|联系).*")) continue;
            if (clause.matches("(?s).*(?:不是|并非|并不是)我写这(?:篇|段).*")) continue;
            if (clause.matches("(?s).*(?:我(?:已经|刚刚|刚才)(?:修复|修改|部署|上线|跑过|测试过)|(?:今晚|明天|稍后)(?:我会|给你|就|会)?(?:修复|修改|上线|部署)|我(?:来|会|将|准备|打算)(?:帮你|给你|去|马上|立即)?(?:修复|修改|上线|部署|联系)|我写这(?:篇|段)|我(?:的老婆|老婆叫)).*")) return true;
        }
        return false;
    }

    public static boolean isDetailed(Category category) {
        return category == Category.QUESTION || category == Category.CORRECTION || category == Category.NEGATIVE_FEEDBACK;
    }

    private static String normalized(String text) {
        return nullToEmpty(text).replaceAll("[\\p{Punct}\\s，。！？、；：]", "").toLowerCase(java.util.Locale.ROOT);
    }

    public static double evaluateQuality(String reply, String comment, Category category, List<CommentThreadContext.Entry> context) {
        String normalized = normalized(reply);
        if (context != null && normalized.length() >= 12) {
            Set<String> current = extractHanBigrams(normalized);
            for (CommentThreadContext.Entry turn : context) {
                if (!turn.assistant || !turn.replyPath) continue;
                Set<String> previous = extractHanBigrams(turn.content);
                int intersection = 0;
                for (String pair : current) if (previous.contains(pair)) intersection++;
                int union = current.size() + previous.size() - intersection;
                if (union > 0 && (double) intersection / union >= 0.88) return 0.2;
            }
        }
        return evaluateQuality(reply, comment, category);
    }

    private static boolean containsUnicodeEmoji(String content) {
        for (int offset = 0; offset < content.length();) {
            int codePoint = content.codePointAt(offset);
            if ((codePoint >= 0x1F000 && codePoint <= 0x1FAFF)
                    || (codePoint >= 0x2600 && codePoint <= 0x27BF)
                    || (codePoint >= 0x1F1E6 && codePoint <= 0x1F1FF)) {
                return true;
            }
            offset += Character.charCount(codePoint);
        }
        return false;
    }

    private static boolean containsEmoticon(String content) {
        return Pattern.compile(
                "(?i)(^|\\s)(?:[:;=8x][\\-^']?[)(/dpo]|\\^[_-]?\\^|t[_-]?t)(?=\\s|$|[，。！？,.!?])")
                .matcher(content)
                .find();
    }

    /**
     * 清理回复内容
     */
    private static String cleanReplyContent(String content) {
        if (content == null) {
            return "";
        }

        content = content.trim();

        // 去除常见的AI回复前缀
        String[] prefixesToRemove = {
                "AI回复：", "AI回复:", "回复：", "回复:",
                "博主回复：", "博主回复:", "回答：", "回答:",
                "以下是回复：", "以下是回复:",
        };

        for (String prefix : prefixesToRemove) {
            if (content.startsWith(prefix)) {
                content = content.substring(prefix.length()).trim();
                break;
            }
        }

        // 去除系统内部表情图片标记 [表情图片:https://...]
        content = content.replaceAll("\\[表情图片:https?://[^\\]]+\\]", "");

        // 修复缺少结尾冒号的表情格式 [:表情名] -> [:表情名:]
        // 匹配 [:xxx] 但不匹配 [:xxx:] 的情况
        content = content.replaceAll("\\[:([a-zA-Z0-9_@-]+)(?<!:)](?!:)", "[:$1:]");

        // 清理多余的空格（可能由上面的替换产生）
        content = content.replace("\r\n", "\n").trim();

        return content;
    }
}
