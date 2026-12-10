package com.zou.blog.service;

import com.zou.blog.util.CommentContentHtml;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import java.util.regex.Pattern;

/** Finds current-user image-creation candidates; semantic and safety checks run before generation. */
public final class ExplicitImageRequest {
    private static final String VISUAL = "(?:图片|图像|插画|照片|海报|封面|壁纸|头像|配图|示意图|流程图|架构图|结构图|关系图|效果图|设计图|图表|草图|漫画|肖像|图(?:[：:，,]|$))";
    private static final Pattern CANCEL = Pattern.compile("(?is)(?:不要|不用|无需|别|不必|禁止|不需要|不想|不打算|不是要|不是真的要)[^，,。！？!?；;\\n]{0,12}(?:生成|画|绘制|创作|制作|生图|出图)"
            + "|(?:do not|don't|no need(?: to)?)\\s+(?:(?:really|actually|ever)\\s+)?(?:generate|create|draw|paint|make|render)\\b"
            + "|^(?:但是|不过|还是|但)?\\s*(?:算了|取消|不要了|不用了)(?:吧|了)?$");
    private static final Pattern REQUEST = Pattern.compile("(?is)(?:(?:生成|创作|制作|做|出)[^。！？!?；;\\n]{0,100}" + VISUAL
            + "|(?:生成|来|做|整|出)\\s*(?:一|两|几|[1-4])?\\s*(?:张|幅)[^。！？!?；;\\n]*"
            + "|(?:画|绘制)(?:[^。！？!?；;\\n]{0,100}" + VISUAL + "|(?:一|两|几|[1-4])(?:张|幅|个|只)[^。！？!?；;\\n]*|(?:个|一下|下|出)[^。！？!?；;\\n]+|图)"
            + "|^(?:请(?:你)?|帮我|给我|麻烦(?:你)?(?:帮我)?)?\\s*(?:画|绘制|渲染)[^。！？!?；;\\n]{1,100}"
            + "|(?:帮我|给我|为我|能否|可以|能不能|麻烦你|请你|帮忙)\\s*(?:画|绘制|渲染)[^。！？!?；;\\n]+"
            + "|(?:想要|想看|想看看|希望|需要|给我|求)[^。！？!?；;\\n]{0,100}" + VISUAL
            + "|(?:把|将)[^。！？!?；;\\n]{0,100}(?:变成|转成|转换为|改成|画成)[^。！？!?；;\\n]{0,30}" + VISUAL
            + "|(?:生图|出图)(?:[：:，,]|$)"
            + "|\\b(?:draw|paint|render)\\s+[^.!?;\\n]+"
            + "|\\b(?:generate|create|make|want|need|show me|would like|i'd like|give me)\\b[^.!?;\\n]{0,100}\\b(?:image|picture|illustration|photo|poster|wallpaper|avatar|portrait)\\b)");
    private ExplicitImageRequest() { }

    public static boolean isFollowUp(String content) {
        boolean requested = false;
        for (String clause : currentText(content).split("[，,。！？!?；;\\n]")) {
            if (cancelsAll(clause)) { requested = false; continue; }
            if (clause.matches("(?s).*(?:不要|别|不用|无需|不想|不必|不需要).{0,8}(?:改|换|变|调整|重画|保持).*")) continue;
            if(clause.matches("(?is).*(?:don't|do not|no need).{0,16}(?:edit|modify|retouch|change|replace|remove).*"))continue;
            if(clause.trim().matches("(?is)^(?:如何|怎么|怎样|how to).*(?:改|修图|编辑|edit|modify|retouch).*"))continue;
            if(clause.matches("(?is).*(?:修图|改图|P图|卡通化|动漫化|(?:修改|编辑|修复|美化|调整).{0,15}(?:图|照片|颜色|背景|衣服|光线)|(?:背景|颜色|衣服|主体|光线).{0,15}(?:换|改|调)|(?:把|将).{0,40}(?:去掉|移除|替换|调亮|变亮)|\\b(?:edit|modify|retouch|recolor|change|replace|remove)\\b).*") )requested=true;
            if (clause.matches("(?is).*(?:重新生成|重新出图|重新来一张|再生成(?:一张|一次)?|再来一版|再来一张|再画一张|重新画|重画|(?:换|改|变)成|保持.{0,15}(?:构图|风格)|(?:调整|修改|更换).{0,15}(?:颜色|背景|主体|光线|猫|风格)|\\bregenerate\\b).*")) requested = true;
        }
        return requested;
    }

    private static boolean cancelsAll(String clause) {
        return clause.trim().matches("(?is)(?:(?:但是|不过|还是|但)?(?:算了|取消|不要了|不用了|不改了)(?:吧|了)?|.*(?:不要|不用|无需|别|不必|禁止|不需要|不想|不打算|不是要|不是真的要)(?:真的|实际|再|继续|帮我|直接|自动)?(?:生成|画|绘制|创作|制作|生图|出图)(?:图片|照片|图像|图|了|吧)*)");
    }

    public static boolean isCandidate(String content) { return matches(content) || isFollowUp(content); }

    public static String currentText(String content) {
        if (content == null) return "";
        String limited = content.substring(0, Math.min(6000, content.length()));
        Document document = Jsoup.parse(CommentContentHtml.decodeEntitiesRecursively(limited));
        document.select("blockquote,pre,code").remove();
        return document.body().wholeText().replaceAll("(?ms)```.*?```", "")
                .replaceAll("(?m)^\\s*>.*$", "").trim();
    }

    public static boolean matches(String content) {
        String text = currentText(content).replaceAll("`[^`]*`", "")
                .replaceAll("[“「『‘\"][^”」』’\"]*[”」』’\"]", "");
        boolean requested = false;
        // A salutation is not an authorization boundary; commas may precede a real request.
        // Later cancellation wins, while a later affirmative request can replace an earlier one.
        for (String clause : text.split("[，,。！？!?；;\\n]")) {
            String normalized = clause.trim().replaceFirst("^(?:(?:主播|博主|老师|大佬|助手|小编|你好呀|你好|您好)[\\s：:]*){1,3}", "");
            if (CANCEL.matcher(normalized).find()) { if (cancelsAll(normalized)) requested = false; continue; }
            if (normalized.matches("(?is).*(?:如何|怎么|怎样)[^。！？!?；;]{0,30}(?:生成|画|绘制|制作|创作|生图).*")) continue;
            if (normalized.matches("(?is).*需要哪些.*")) continue;
            if (normalized.matches("(?is)^(?:示例|例子|引用|文章(?:中|里)?说|这篇文章|how to).*")) continue;
            if (normalized.matches("(?is).*(?:生成|创作|制作|画|绘制)[^，,]{0,160}(?:代码|脚本|函数|程序|摘要|文章|文案|提示词|接口|教程|类|网站|实现|文字|说明|示例|数据库表|数据表)\\s*$")) continue;
            if (normalized.matches("(?is).*(?:image|picture|photo)\\s+(?:(?:processing|generation|recognition)\\s+)?(?:code|function|script|tutorial|prompt|api)\\b.*")) continue;
            if (normalized.matches("(?is).*(?:generate|create|make)\\s+(?:an?\\s+)?(?:prompt|code|function|script|tutorial|api)\\b.*")) continue;
            if (REQUEST.matcher(normalized).find()) requested = true;
        }
        return requested;
    }
}
