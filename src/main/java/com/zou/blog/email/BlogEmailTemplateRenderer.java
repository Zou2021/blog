package com.zou.blog.email;

import com.zou.blog.util.BlogIdentity;
import com.zou.blog.util.CommentContentHtml;

import java.time.Year;

/**
 * 博客事务邮件统一模板。
 *
 * <p>以表格布局和内联样式作为兼容基线，确保移动端邮件客户端过滤 style 标签后仍可正常显示。</p>
 */
public final class BlogEmailTemplateRenderer {

    private static final String THEME_MARKER = "blog-notification-v2";

    /**
     * 媒体查询只负责移动端增强，邮件的可读性不依赖该样式块。
     */
    private static final String RESPONSIVE_STYLE =
            "html,body{margin:0!important;padding:0!important;width:100%!important;}"
                    + "table{border-spacing:0;mso-table-lspace:0pt;mso-table-rspace:0pt;}"
                    + "a{text-decoration:none;}"
                    + "@media only screen and (max-width:620px){"
                    + ".email-shell{padding:0!important;background-color:#ffffff!important;}"
                    + ".email-container{width:100%!important;max-width:100%!important;"
                    + "border:0!important;border-radius:0!important;box-shadow:none!important;}"
                    + ".email-header{padding:22px 16px!important;}"
                    + ".email-title{font-size:21px!important;line-height:1.35!important;}"
                    + ".email-subtitle{font-size:14px!important;line-height:1.6!important;}"
                    + ".email-content{padding:24px 16px!important;}"
                    + ".email-footer{padding:18px 14px!important;}"
                    + ".cta-button{display:block!important;"
                    + "padding:14px 20px!important;}"
                    + "}";

    private BlogEmailTemplateRenderer() {
    }

    public static String renderNewComment(String recipient, String articleTitle,
                                          String contentHtml, String pageUrl) {
        String body = renderGreeting(recipient)
                + renderStatusBox("博客收到一条新留言",
                        "《" + escapeHtml(articleTitle) + "》下有了新的留言，已通过审核。", false)
                + renderContentBox("留言内容", contentHtml, false);
        return renderShell("博客新留言提醒", "✉", "收到新留言", "读者与你分享了新的想法",
                body, "查看并回复留言", pageUrl, null);
    }

    public static String renderNotification(String recipient, String articleTitle,
                                            String contentHtml, String pageUrl) {
        String safeTitle = escapeHtml(articleTitle);
        String statusText = safeTitle.isEmpty()
                ? "您关注的评论收到了新回复，请及时查看。"
                : "您在《" + safeTitle + "》中参与的讨论有了新回复。";
        String body = renderGreeting(recipient)
                + renderStatusBox(
                        "评论收到了新回复",
                        statusText,
                        false)
                + renderContentBox("回复内容", contentHtml, false);
        return renderShell(
                "评论回复提醒",
                "✉",
                "收到新回复",
                "您关注的讨论有了新动态",
                body,
                "查看完整对话",
                pageUrl,
                null);
    }

    /** 后台安全邮件复用相同的页眉、内容区和页脚，不进入评论通知队列。 */
    public static String renderImageDeleteCode(String code, int validMinutes) {
        String body = renderGreeting("博主")
                + renderStatusBox("确认删除图片", "你正在博客后台「附件管理」删除七牛图片。", false)
                + "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\""
                + " border=\"0\" style=\"width:100%;table-layout:fixed;border-collapse:collapse;\">"
                + "<tr><td align=\"center\" style=\"padding:20px 8px;background-color:#f0f9ff;\">"
                + "<p style=\"margin:0 0 10px;font-size:13px;color:#64748b;line-height:1.6;\">删除图片验证码</p>"
                + "<p class=\"verification-code\" style=\"margin:0;font-family:Consolas,Menlo,monospace;"
                + "font-size:32px;line-height:1.4;font-weight:700;letter-spacing:6px;color:#0369a1;\">"
                + escapeHtml(code) + "</p>"
                + "<p style=\"margin:12px 0 0;font-size:13px;line-height:1.7;color:#475569;\">"
                + validMinutes + " 分钟内有效，请勿转发或告诉他人。</p></td></tr></table>"
                + renderSpacer(20)
                + "<p style=\"margin:0;color:#475569;font-size:14px;line-height:1.8;\">"
                + "验证通过后，本次登录内删除图片不再需要验证码。</p>";
        return renderShell("删除图片验证码", "◆", "确认你的操作", "博客后台安全提醒",
                body, null, null, "如果不是你本人操作，请立即修改后台密码。");
    }

    public static String renderAuditApprovedFallback(String nickname,
                                                     String articleTitle,
                                                     String commentContentHtml,
                                                     String pageUrl) {
        String body = renderGreeting(nickname)
                + renderStatusBox(
                        "审核状态：已通过",
                        "您的评论已通过审核并发布在《"
                                + escapeHtml(articleTitle)
                                + "》下方。AI回复暂未生成，不影响评论正常展示。",
                        true)
                + renderContentBox("您的评论内容", commentContentHtml, false);
        return renderShell(
                "评论审核通过通知",
                "✓",
                "审核通过",
                "您的评论已经发布",
                body,
                "查看我的评论",
                pageUrl,
                "AI回复暂时不可用，您无需重复提交评论。");
    }

    /** AI 审核重试耗尽仍失败，提醒博主去后台手动审核。 */
    public static String renderAuditFailedForBlogger(String nickname,
                                                     String articleTitle,
                                                     String commentContentHtml,
                                                     String reason,
                                                     String adminUrl) {
        String body = renderGreeting("博主")
                + renderStatusBox(
                        "审核状态：AI 审核失败",
                        "来自「" + escapeHtml(nickname) + "」的评论在《"
                                + escapeHtml(articleTitle)
                                + "》下方，AI 审核重试后仍未成功，需要你手动处理。"
                                + "失败原因：" + escapeHtml(reason == null ? "未知" : reason),
                        false)
                + renderContentBox("待审核的评论", commentContentHtml, false);
        return renderShell(
                "评论待人工审核",
                "!",
                "需要手动审核",
                "AI 审核未能完成",
                body,
                "去后台处理",
                adminUrl,
                "手动通过后，系统会自动补发一封通知给评论作者。");
    }

    public static String renderBlockedForBlogger(Integer commentId, String nickname, String articleTitle,
                                                  String commentContentHtml, String reason, boolean reply) {
        String kind=reply?"回复":"留言";
        String body=renderGreeting("博主")+renderStatusBox("审核状态：已屏蔽",
                "来自「"+escapeHtml(nickname)+"」的"+kind+"在《"+escapeHtml(articleTitle)+"》中被屏蔽。"
                        +"编号："+commentId+"。屏蔽原因："+escapeHtml(reason==null||reason.trim().isEmpty()?"未提供":reason),false)
                +renderContentBox("被屏蔽的"+kind,commentContentHtml,false);
        return renderShell("有"+kind+"被屏蔽","!","需要人工复核",kind+"已被屏蔽",body,"查看并审核这条"+kind,
                BlogIdentity.siteUrl() + "/admin/comments?commentId="+commentId,
                "内容目前不会公开展示，请登录后台核对原因后决定是否通过。");
    }

    public static String renderApprovedAndReplied(String nickname,
                                                  String articleTitle,
                                                  String commentContentHtml,
                                                  String replyContentHtml,
                                                  String pageUrl) {
        String body = renderGreeting(nickname)
                + renderStatusBox(
                        "审核通过，并已收到回复",
                        "您的评论已发布在《"
                                + escapeHtml(articleTitle)
                                + "》下方，AI助手也已完成回复。",
                        true)
                + renderContentBox("您的评论内容", commentContentHtml, false)
                + renderContentBox("AI助手回复", replyContentHtml, true);
        return renderShell(
                "评论审核通过并已回复",
                "✓",
                "审核通过并已回复",
                "您的评论和回复均已发布",
                body,
                "查看完整对话",
                pageUrl,
                "以上回复由AI生成，仅供交流参考。");
    }

    private static String renderGreeting(String recipient) {
        return "<p class=\"greeting\" style=\"margin:0 0 20px;color:#334155;"
                + "font-size:16px;line-height:1.75;\">您好，"
                + "<strong style=\"color:#0369a1;\">"
                + escapeHtml(recipient)
                + "</strong>！</p>";
    }

    private static String renderStatusBox(String title, String description, boolean success) {
        String background = success ? "#ecfdf3" : "#f0f9ff";
        String border = success ? "#22c55e" : "#0ea5e9";
        String titleColor = success ? "#15803d" : "#0369a1";
        String textColor = success ? "#166534" : "#0c4a6e";
        String className = success ? "status-box success" : "status-box";
        return "<table role=\"presentation\" class=\"" + className + "\" width=\"100%\""
                + " cellspacing=\"0\" cellpadding=\"0\" border=\"0\" bgcolor=\""
                + background
                + "\" style=\"width:100%;margin:0;table-layout:fixed;border-collapse:separate;"
                + "background-color:"
                + background
                + ";border-left:4px solid "
                + border
                + ";border-radius:12px;\">"
                + "<tr><td style=\"padding:17px 18px;\">"
                + "<h3 style=\"margin:0 0 8px;color:"
                + titleColor
                + ";font-size:17px;line-height:1.5;font-weight:700;\">"
                + title
                + "</h3>"
                + "<p style=\"margin:0;color:"
                + textColor
                + ";font-size:14px;line-height:1.75;word-wrap:break-word;overflow-wrap:anywhere;word-break:break-word;\">"
                + description
                + "</p>"
                + "</td></tr></table>"
                + renderSpacer(20);
    }

    private static String renderContentBox(String label, String contentHtml, boolean highlighted) {
        String background = highlighted ? "#f0f9ff" : "#f8fafc";
        String border = highlighted ? "#bae6fd" : "#e2e8f0";
        String labelColor = highlighted ? "#0369a1" : "#64748b";
        String className = highlighted ? "section-box" : "content-box";
        return "<table role=\"presentation\" class=\"" + className + "\" width=\"100%\""
                + " cellspacing=\"0\" cellpadding=\"0\" border=\"0\" bgcolor=\""
                + background
                + "\" style=\"width:100%;margin:0;table-layout:fixed;border-collapse:separate;"
                + "background-color:"
                + background
                + ";border:1px solid "
                + border
                + ";border-radius:12px;\">"
                + "<tr><td style=\"padding:18px;word-wrap:break-word;overflow-wrap:anywhere;word-break:break-word;\">"
                + "<h4 style=\"margin:0 0 12px;color:"
                + labelColor
                + ";font-size:"
                + (highlighted ? "15px" : "13px")
                + ";line-height:1.5;font-weight:700;\">"
                + escapeHtml(label)
                + "</h4>"
                + "<div class=\"content-html\" style=\"margin:0;color:#334155;"
                + "font-size:15px;line-height:1.8;word-wrap:break-word;overflow-wrap:anywhere;"
                + "word-break:break-word;\">"
                + CommentContentHtml.normalizeForEmail(contentHtml)
                + "</div>"
                + "</td></tr></table>"
                + renderSpacer(20);
    }

    private static String renderShell(String documentTitle, String icon, String heading,
                                      String subtitle, String body, String buttonLabel,
                                      String pageUrl, String tip) {
        return "<!DOCTYPE html>"
                + "<html lang=\"zh-CN\">"
                + "<head>"
                + "<meta charset=\"UTF-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1.0\">"
                + "<meta name=\"x-apple-disable-message-reformatting\">"
                + "<title>" + escapeHtml(documentTitle) + "</title>"
                + "<style type=\"text/css\">" + RESPONSIVE_STYLE + "</style>"
                + "</head>"
                + "<body style=\"margin:0;padding:0;background-color:#f1f5f9;"
                + "font-family:'PingFang SC','Microsoft YaHei','Segoe UI',Arial,sans-serif;"
                + "color:#334155;-webkit-text-size-adjust:100%;\">"
                + "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\""
                + " border=\"0\" bgcolor=\"#f1f5f9\" style=\"width:100%;table-layout:fixed;"
                + "background-color:#f1f5f9;border-collapse:collapse;\">"
                + "<tr><td class=\"email-shell\" align=\"center\" style=\"padding:24px 8px;\">"
                // Outlook 桌面版用固定宽度外框；其它客户端以百分比布局适配手机。
                + "<!--[if mso]><table role=\"presentation\" width=\"600\" align=\"center\""
                + " cellpadding=\"0\" cellspacing=\"0\" border=\"0\"><tr><td><![endif]-->"
                + "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\""
                + " border=\"0\" bgcolor=\"#ffffff\" class=\"email-container\""
                + " data-email-theme=\"" + THEME_MARKER + "\""
                + " style=\"width:100%;max-width:600px;table-layout:fixed;background-color:#ffffff;"
                + "border:1px solid #dbe3ed;border-radius:16px;border-collapse:separate;"
                + "overflow:hidden;box-shadow:0 4px 24px rgba(15,23,42,.06);\">"
                + renderHeader(icon, heading, subtitle)
                + "<tr><td class=\"email-content\" bgcolor=\"#ffffff\""
                + " style=\"padding:28px 24px;background-color:#ffffff;word-wrap:break-word;overflow-wrap:anywhere;word-break:break-word;\">"
                + body
                + renderButton(buttonLabel, pageUrl)
                + renderOptionalTip(tip)
                + "</td></tr>"
                + renderFooter()
                + "</table>"
                + "<!--[if mso]></td></tr></table><![endif]-->"
                + "</td></tr></table>"
                + "</body>"
                + "</html>";
    }

    private static String renderHeader(String icon, String heading, String subtitle) {
        return "<tr><td class=\"email-header\" align=\"left\" bgcolor=\"#0369a1\""
                + " style=\"padding:26px 24px;background-color:#0369a1;text-align:left;\">"
                + "<p style=\"margin:0 0 14px;color:#e0f2fe;font-size:12px;line-height:1.6;\">"
                + "Mayday · 博客通知</p>"
                + "<h1 class=\"email-title\" style=\"margin:0 0 8px;"
                + "color:#ffffff !important;font-size:24px;line-height:1.4;font-weight:700;\">"
                + escapeHtml(icon) + "&nbsp; "
                + escapeHtml(heading)
                + "</h1>"
                + "<p class=\"email-subtitle\" style=\"margin:0;color:#e0f2fe !important;"
                + "font-size:15px;line-height:1.6;\">"
                + escapeHtml(subtitle)
                + "</p>"
                + "</td></tr>";
    }

    private static String renderButton(String buttonLabel, String pageUrl) {
        if (buttonLabel == null || pageUrl == null) {
            return "";
        }
        return "<div style=\"margin:20px 0 4px;text-align:center;\">"
                + "<a href=\""
                + escapeHtml(pageUrl)
                + "\" class=\"cta-button\" style=\"display:inline-block;max-width:100%;box-sizing:border-box;"
                + "padding:14px 24px;background-color:#0369a1;border-radius:8px;"
                + "color:#ffffff !important;font-size:15px;line-height:1.5;"
                + "font-weight:700;text-align:center;text-decoration:none;"
                + "word-wrap:break-word;\">"
                + escapeHtml(buttonLabel)
                + "</a></div>";
    }

    private static String renderOptionalTip(String tip) {
        if (tip == null || tip.trim().isEmpty()) return "";
        return "<div style=\"height:1px;line-height:1px;font-size:0;margin:28px 0;background-color:#e2e8f0;\">&nbsp;</div>"
                + renderTip(tip);
    }

    private static String renderTip(String tip) {
        return "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\""
                + " border=\"0\" bgcolor=\"#f0f9ff\" style=\"width:100%;"
                + "table-layout:fixed;background-color:#f0f9ff;border-left:4px solid #0ea5e9;"
                + "border-radius:10px;border-collapse:separate;\">"
                + "<tr><td style=\"padding:17px 18px;\">"
                + "<h4 style=\"margin:0 0 8px;color:#0369a1;font-size:14px;"
                + "line-height:1.5;font-weight:700;\">温馨提示</h4>"
                + "<p style=\"margin:0;color:#0c4a6e;font-size:13px;line-height:1.75;\">"
                + escapeHtml(tip)
                + "</p>"
                + "</td></tr></table>";
    }

    private static String renderFooter() {
        return "<tr><td class=\"email-footer\" align=\"center\" bgcolor=\"#f8fafc\""
                + " style=\"padding:23px 18px;background-color:#f8fafc;"
                + "border-top:1px solid #e2e8f0;text-align:center;\">"
                + "<p style=\"margin:0 0 5px;color:#64748b;font-size:13px;line-height:1.6;\">"
                + "© "
                + Year.now().getValue()
                + " Mayday博客｜精彩源于分享</p>"
                + "<p style=\"margin:0;color:#94a3b8;font-size:12px;line-height:1.6;\">"
                + "此邮件由系统自动发送，请勿直接回复</p>"
                + "</td></tr>";
    }

    private static String renderSpacer(int height) {
        return "<div style=\"height:"
                + height
                + "px;line-height:"
                + height
                + "px;font-size:0;\">&nbsp;</div>";
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
