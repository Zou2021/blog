package com.zou.blog.model.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.io.Serializable;
import java.util.Date;

@TableName("mayday_article")
public class Article implements Serializable {
    private Integer id;
    private Integer userId;

    private String articleContent;

    private String articleContentMd;

    private Date articleNewstime;

    private Integer articleStatus;

    private String articleSummary;

    private String articleThumbnail;

    private String articleTitle;

    private Integer articleType;

    private String articlePost;

    private Integer articleComment;

    private Date articleUpdatetime;

    private String articleUrl;

    private Long articleViews;

    /**
     * 搜索结果摘要。不是数据库列，只在关键词搜索时由服务端计算后填入，
     * 供搜索页直接渲染，避免把整篇正文发到浏览器再由前端截取。
     */
    private transient String searchSnippet;
    private transient long searchTotal;
    public long getSearchTotal() { return searchTotal; }
    public void setSearchTotal(long searchTotal) { this.searchTotal = searchTotal; }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Integer getUserId() {
        return userId;
    }

    public void setUserId(Integer userId) {
        this.userId = userId;
    }

    public String getArticleContent() {
        return articleContent;
    }

    public void setArticleContent(String articleContent) {
        this.articleContent = articleContent == null ? null : articleContent.trim();
    }

    public String getArticleContentMd() {
        return articleContentMd;
    }

    public void setArticleContentMd(String articleContentMd) {
        this.articleContentMd = articleContentMd == null ? null : articleContentMd.trim();
    }

    public Date getArticleNewstime() {
        return articleNewstime;
    }

    public void setArticleNewstime(Date articleNewstime) {
        this.articleNewstime = articleNewstime;
    }

    public Integer getArticleStatus() {
        return articleStatus;
    }

    public void setArticleStatus(Integer articleStatus) {
        this.articleStatus = articleStatus;
    }

    public String getArticleSummary() {
        return articleSummary;
    }

    public void setArticleSummary(String articleSummary) {
        this.articleSummary = articleSummary == null ? null : articleSummary.trim();
    }

    public String getArticleThumbnail() {
        return articleThumbnail;
    }

    public void setArticleThumbnail(String articleThumbnail) {
        this.articleThumbnail = articleThumbnail == null ? null : articleThumbnail.trim();
    }

    /**
     * 卡片列表（分类、标签、搜索页）展示用的封面：七牛封面换成首页同款 720 宽 webp 缩略图，
     * 原图单张 1~3.7 MB，一页 12 张就是 10~20 MB。非七牛的外链原样返回。只用于渲染，不入库。
     */
    public String getArticleThumbnailCard() {
        return com.zou.blog.util.QiniuImageUrlUtil.homeThumbnail(articleThumbnail);
    }

    public String getArticleTitle() {
        return articleTitle;
    }

    public void setArticleTitle(String articleTitle) {
        this.articleTitle = articleTitle == null ? null : articleTitle.trim();
    }

    public Integer getArticleType() {
        return articleType;
    }

    public void setArticleType(Integer articleType) {
        this.articleType = articleType;
    }

    public String getArticlePost() {
        return articlePost;
    }

    public void setArticlePost(String articlePost) {
        this.articlePost = articlePost == null ? null : articlePost.trim();
    }

    public Integer getArticleComment() {
        return articleComment;
    }

    public void setArticleComment(Integer articleComment) {
        this.articleComment = articleComment;
    }

    public Date getArticleUpdatetime() {
        return articleUpdatetime;
    }

    public void setArticleUpdatetime(Date articleUpdatetime) {
        this.articleUpdatetime = articleUpdatetime;
    }

    public String getArticleUrl() {
        return articleUrl;
    }

    public void setArticleUrl(String articleUrl) {
        this.articleUrl = articleUrl == null ? null : articleUrl.trim();
    }

    public Long getArticleViews() {
        return articleViews;
    }

    public void setArticleViews(Long articleViews) {
        this.articleViews = articleViews;
    }

    public String getSearchSnippet() {
        return searchSnippet;
    }

    public void setSearchSnippet(String searchSnippet) {
        this.searchSnippet = searchSnippet;
    }
}