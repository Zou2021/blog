package com.zou.blog.util;

import com.zou.blog.model.domain.Article;
import com.zou.blog.model.dto.ArchiveBo;
import com.zou.blog.model.dto.ArchiveYearBo;
import org.springframework.web.util.HtmlUtils;

import java.text.SimpleDateFormat;
import java.util.List;

/**
 * 归档页的年份/月份/文章列表，直接拼成 HTML。
 *
 * <p>归档页要列出全部文章（358 篇），每篇 5 个 Thymeleaf 表达式，数据虽已缓存，每次请求仍要把
 * 近两千个表达式重新求值一遍：热缓存下也要 260 ms。拼好的 HTML 与数据一起缓存，文章增删改时一并失效。
 * 结构与 class 必须与 themes/pinghsu/archives.html 原先的模板保持一致（archives.css 和页内脚本依赖它）。</p>
 */
public final class ArchiveHtmlRenderer {

    private ArchiveHtmlRenderer() {
    }

    /**
     * @return archive-index-list 的内部 HTML；没有文章时返回空串
     */
    public static String render(List<ArchiveYearBo> years) {
        if (years == null || years.isEmpty()) {
            return "";
        }
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd");
        SimpleDateFormat monthDay = new SimpleDateFormat("MM-dd");
        StringBuilder html = new StringBuilder(128 * 1024);
        for (int index = 0; index < years.size(); index++) {
            ArchiveYearBo year = years.get(index);
            html.append("<details class=\"archive-index-year\"").append(index == 0 ? " open=\"open\"" : "").append('>')
                    .append("<summary class=\"archive-index-year-summary\">")
                    .append("<span class=\"archive-index-year-title\"><strong>").append(escape(year.getYear()))
                    .append("</strong><span>年</span></span>")
                    .append("<span class=\"archive-index-year-count\">共 <b>").append(year.getArticleCount())
                    .append("</b> 篇</span>")
                    .append("<i class=\"fa fa-angle-down archive-index-year-chevron\" aria-hidden=\"true\"></i>")
                    .append("</summary>")
                    .append("<div class=\"archive-index-year-panel\"><div class=\"archive-index-year-panel-inner\">");
            for (ArchiveBo month : year.getMonths()) {
                html.append("<section class=\"archive-index-month\" aria-label=\"").append(month.getMonth()).append("月\">")
                        .append("<span class=\"archive-index-month-dot\" aria-hidden=\"true\"></span>")
                        .append("<div class=\"archive-index-month-card\">")
                        .append("<header class=\"archive-index-month-head\"><h2><strong>").append(month.getMonth())
                        .append("</strong><span>月</span></h2><span><b>").append(month.getArticleCount())
                        .append("</b> 篇</span></header>")
                        .append("<div class=\"archive-index-entries\">");
                if (month.getArticles() != null) {
                    for (Article article : month.getArticles()) {
                        long views = article.getArticleViews() == null ? 0L : article.getArticleViews();
                        html.append("<a class=\"archive-index-entry\" href=\"/post/")
                                .append(escape(article.getArticleUrl())).append("\">");
                        if (article.getArticleNewstime() != null) {
                            html.append("<time datetime=\"").append(day.format(article.getArticleNewstime())).append("\">")
                                    .append(monthDay.format(article.getArticleNewstime())).append("</time>");
                        } else {
                            html.append("<time></time>");
                        }
                        html.append("<span class=\"archive-index-entry-title\">").append(escape(article.getArticleTitle()))
                                .append("</span>")
                                .append("<span class=\"archive-index-entry-views\" aria-label=\"浏览量 ").append(views)
                                .append("\" title=\"浏览量 ").append(views).append("\">")
                                .append("<i class=\"fa fa-eye\" aria-hidden=\"true\"></i><span>").append(views)
                                .append("</span></span></a>");
                    }
                }
                html.append("</div></div></section>");
            }
            html.append("</div></div></details>");
        }
        return html.toString();
    }

    private static String escape(String value) {
        return value == null ? "" : HtmlUtils.htmlEscape(value, "UTF-8");
    }
}
