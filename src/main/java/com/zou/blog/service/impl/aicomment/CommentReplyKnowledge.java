package com.zou.blog.service.impl.aicomment;

import com.zou.blog.model.domain.Comments;
import java.util.regex.Pattern;

/** Public, verified context only. Network geolocation never establishes a person's whereabouts. */
public final class CommentReplyKnowledge {
    public static final String IMAGE_CAPABILITY = "本站后台支持按指令生图、参考上传图片创作新图和修改原图。用户只是评价图片、询问能力或讨论方法时正常回应；缺少修改要求时提出具体问题。不要无故声称无法生图或改图，也不能在没有实际图片结果时谎称已经生成。\n";
    private CommentReplyKnowledge() { }
    public static final String PUBLIC_PROFILE = "这是一个个人博客。"
            + "留言支持表情、上传图片和 AI 生图，助手可以结合文章内容回答问题。不向访客推断或介绍私人关系。"
            + "没有确认的职业、单位、住址、年龄、经历和口头禅均未知，不自行补全。";
    private static final Pattern LOCATION = Pattern.compile("(?i)(?:我(?:现在|目前|此刻)?在(?:哪(?:里|儿)?|什么地方)(?:[？?呀啊呢吧吗！!\\s]|$)|我的(?:位置|所在地|归属地)|我的IP(?:归属地|位置|在哪))");
    public static String region(Comments comment) {
        String value = comment == null || comment.getProvince() == null ? "" : org.jsoup.Jsoup.parse(comment.getProvince()).text().trim();
        if (value.isEmpty() || value.matches("(?i).*(?:未知|内网|局域网|unknown|localhost).*")) return "未知";
        // Only the already parsed display region is sent; never use the raw IP/audit-state field.
        value = value.replaceAll("(?<![\\d.])(?:\\d{1,3}\\.){3}\\d{1,3}(?![\\d.])", "")
                .replaceAll("(?i)\\b[0-9a-f]*:[0-9a-f:]+\\b", "").trim();
        return value.isEmpty() ? "未知" : value.substring(0, Math.min(100, value.length()));
    }
    public static String locationReply(Comments comment) {
        String text = com.zou.blog.service.ExplicitImageRequest.currentText(comment == null ? null : comment.getContent());
        if (!LOCATION.matcher(text).find() || text.matches("(?s).*(?:代码|文件|配置|方法|函数|报错|SQL).*")) return null;
        String region = region(comment);
        return "未知".equals(region) ? "这条留言暂时没有可用的 IP 归属地，不能据此判断你在哪。"
                : "这条留言的 IP 归属地显示在" + region + "。不过这只是网络出口的大致位置，不能确定你本人就在当地。";
    }
}
