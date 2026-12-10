package com.zou.blog.service;

import java.util.List;

import com.github.pagehelper.PageInfo;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Category;
import com.zou.blog.model.domain.Tag;
import com.zou.blog.model.dto.ArchiveYearBo;

public interface ArticleService {
    /**
     * 保存文章
     *
     * @param article   文章
     * @param tagTokens 已有标签ID或以 new: 开头的新标签名称
     * @param categorys 分类id
     */
    void save(Article article, String[] tagTokens, Long[] categorys) throws Exception;

    /**
     * 不分页查询所有文章
     *
     * @param status
     * @param post
     */
    List<ArticleCustom> findAllArticle(int status, String post);

    /** 站点地图条目（文章与自建页面），只含链接、类型和时间。 */
    List<ArticleCustom> findSitemapEntries(int status);

    /**
     * 分页查询所有文章
     *
     * @param limit
     * @param page
     * @param articleCustom 文章对象
     * @return
     */
    PageInfo<ArticleCustom> findPageArticle(int page, int limit, ArticleCustom articleCustom);

    /**
     * 首页摘要列表，不加载正文 LONGTEXT 字段。
     */
    PageInfo<ArticleCustom> findHomePageArticle(int page, int limit, ArticleCustom articleCustom);

    /**
     * 状态统计条数
     *
     * @param status 状态
     * @param post   类型
     * @return
     */
    Integer countByStatus(Integer status, String post);

    /**
     * 修改文章状态为回收站
     *
     * @param id
     */
    void remove(int id) throws Exception;

    /**
     * 修改文章状态为回收站
     *
     * @param id
     * @param integer
     */
    void recycle(int id, Integer integer) throws Exception;

    /**
     * id查询文章
     *
     * @param article_id
     * @return
     */
    ArticleCustom findByArticleId(Integer article_id);

    /**
     * 修改文章
     *
     * @param article
     * @param tagTokens 已有标签ID或以 new: 开头的新标签名称
     * @param categorys 分类id
     * @throws Exception
     */
    void update(Article article, String[] tagTokens, Long[] categorys) throws Exception;

    /**
     * 归档
     *
     * @return
     */
    List<ArchiveYearBo> archives();

    /** 归档页列表的 HTML（与 archives() 同一份数据，一起缓存、一起失效）。 */
    String archivesHtml();

    /**
     * 统计重复链接
     *
     * @param articleUrl 文章链接
     * @return
     */
    int findRepeatByUrl(String articleUrl);

    /**
     * 文章链接查询
     *
     * @param articleUrl
     * @param status
     * @return 文章
     */
    ArticleCustom findByArticleUrl(String articleUrl, Integer status);

    /**
     * 分页查询分类下的所有文章
     *
     * @param page
     * @param limit
     * @param category
     * @param status   文章状态
     * @return
     */
    PageInfo<ArticleCustom> findArtileByCategory(int page, int limit, Category category, int status);

    /**
     * 分页查询标签下的所有文章
     *
     * @param page
     * @param limit
     * @param tag
     * @param status
     * @return
     */
    PageInfo<ArticleCustom> findArtileByTag(Integer page, Integer limit, Tag tag, int status);

    /**
     * 标题分页搜索文章
     *
     * @param keywords
     * @param page
     * @param limit
     * @return
     */
    PageInfo<Article> findArticleByKeywords(String keywords, Integer page, Integer limit);

    /**
     * 浏览量原子自增，不清空文章缓存
     *
     * @param id 文章ID
     */
    void increaseArticleViews(Integer id);

    /**
     * 查询侧边栏文章列表（带缓存）
     *
     * @param status 文章状态
     * @param post   文章类型
     * @return 文章列表（只包含必要字段）
     */
    List<ArticleCustom> findSidebarArticles(int status, String post);

    List<ArticleCustom> findHotSidebarArticles(int status, String post, int limit);

    List<ArticleCustom> findLatestSidebarArticles(int status, String post, int limit);
}
