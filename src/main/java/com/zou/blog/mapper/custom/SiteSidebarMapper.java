package com.zou.blog.mapper.custom;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 流萤主题侧栏用的站点数据（分类/标签文章数、文章总数、通栏大图）。
 * 只统计已发布文章（article_status = 0）；结果由 SiteSidebarService 缓存，不走每次请求。
 */
@Mapper
public interface SiteSidebarMapper {

    @Select("SELECT c.category_name AS name, c.category_url AS url, COUNT(a.id) AS total "
            + "FROM mayday_category c "
            + "JOIN mayday_article_category ac ON ac.category_id = c.category_id "
            + "JOIN mayday_article a ON a.id = ac.article_id AND a.article_status = 0 "
            + "GROUP BY c.category_id, c.category_name, c.category_url "
            + "ORDER BY total DESC, c.category_id")
    List<Map<String, Object>> categoryCounts();

    @Select("SELECT t.tag_name AS name, t.tag_url AS url, COUNT(a.id) AS total "
            + "FROM mayday_tag t "
            + "JOIN mayday_article_tag rel ON rel.tag_id = t.tag_id "
            + "JOIN mayday_article a ON a.id = rel.article_id AND a.article_status = 0 "
            + "GROUP BY t.tag_id, t.tag_name, t.tag_url "
            + "ORDER BY total DESC, t.tag_id")
    List<Map<String, Object>> tagCounts();

    @Select("SELECT COUNT(*) FROM mayday_article WHERE article_status = 0")
    long articleCount();

    /** 搜索弹层里的「最近文章」：最新 5 篇已发布文章（只要标题和地址）。 */
    @Select("SELECT article_title AS name, article_url AS url, 0 AS total FROM mayday_article "
            + "WHERE article_status = 0 AND article_post = 'post' "
            + "ORDER BY article_newstime DESC LIMIT 5")
    List<Map<String, Object>> recentArticles();

    @Select("SELECT article_thumbnail FROM mayday_article "
            + "WHERE article_status = 0 AND article_thumbnail IS NOT NULL AND article_thumbnail <> '' "
            + "ORDER BY article_newstime DESC LIMIT 1")
    String latestCover();
}
