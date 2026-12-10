package com.zou.blog.mapper.custom;

import java.util.List;

import org.apache.ibatis.annotations.Param;

import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Category;
import com.zou.blog.model.domain.Tag;
import com.zou.blog.model.dto.ArchiveBo;

public interface ArticleMapperCustom {

    List<ArticleCustom> articleMapperCustom(@Param(value = "status") int status);

    /**
     * 使用MySQL全文索引搜索文章
     * @param keywords 搜索关键词
     * @param post 文章类型
     * @param status 文章状态
     * @return 文章列表
     */
    List<Article> searchByVisibleText(@Param("keywords") String keywords,
                                      @Param("post") String post,
                                      @Param("status") Integer status,
                                      @Param("offset") Integer offset,
                                      @Param("limit") Integer limit);

    Long countSearchByVisibleText(@Param("keywords") String keywords,
                                  @Param("post") String post,
                                  @Param("status") Integer status);

    @org.apache.ibatis.annotations.Update("UPDATE mayday_article SET article_search_text=#{text} WHERE id=#{id}")
    int updateSearchText(@Param("id") Integer id, @Param("text") String text);

    List<ArticleCustom> findAllArticle(@Param(value = "status") int status, @Param(value = "post") String post);

    /** 站点地图用：只取 article_url / article_post / 发布与修改时间。 */
    List<ArticleCustom> findSitemapEntries(@Param(value = "status") int status);


    Integer countByStatus(@Param(value = "status") Integer status, @Param(value = "post") String post);

    void updateStatus(@Param(value = "id") int id, @Param(value = "status") int status);

    ArticleCustom findByArticleId(@Param(value = "id") Integer article_id);

    List<ArchiveBo> findDateAndCount();

    List<ArticleCustom> findPageArticle(ArticleCustom articleCustom);

    List<ArticleCustom> findHomePageArticle(ArticleCustom articleCustom);

    int findRepeatByUrl(@Param(value = "articleUrl") String articleUrl);

    ArticleCustom findByArticleUrl(@Param(value = "articleUrl") String articleUrl, @Param(value = "status") int status);

    /**
     * 浏览量原子自增。
     *
     * <p>不要读出旧值再回写：并发请求会基于同一个旧值各自加一，后写的把先写的覆盖掉，
     * 浏览量会丢失甚至回退。</p>
     */
    int increaseArticleViews(@Param(value = "id") Integer id);

    List<ArticleCustom> findArtileByCategory(@Param("category") Category category, @Param(value = "status") int status);

    List<ArticleCustom> findArtileByTag(@Param("tag") Tag tag, @Param(value = "status") int status);

    /**
     * 查询侧边栏文章列表（只查询必要字段，不包含content）
     * @param status 文章状态
     * @param post 文章类型
     * @return 文章列表
     */
    List<ArticleCustom> findSidebarArticles(@Param(value = "status") int status, @Param(value = "post") String post);

    List<ArticleCustom> findHotSidebarArticles(@Param(value = "status") int status,
                                               @Param(value = "post") String post,
                                               @Param(value = "limit") int limit);

    List<ArticleCustom> findLatestSidebarArticles(@Param(value = "status") int status,
                                                  @Param(value = "post") String post,
                                                  @Param(value = "limit") int limit);
}
