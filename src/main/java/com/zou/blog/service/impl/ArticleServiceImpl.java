package com.zou.blog.service.impl;

import cn.hutool.core.date.DateUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.github.pagehelper.PageInfo;
import com.github.pagehelper.page.PageMethod;
import com.zou.blog.mapper.custom.ArticleMapperCustom;
import com.zou.blog.mapper.custom.CategoryMapperCustom;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.mapper.custom.TagMapperCustom;
import com.zou.blog.mapper.generator.ArticleCategoryMapper;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.mapper.generator.ArticleTagMapper;
import com.zou.blog.model.domain.*;
import com.zou.blog.model.dto.ArchiveBo;
import com.zou.blog.model.dto.ArchiveYearBo;
import com.zou.blog.model.enums.ArticleStatus;
import com.zou.blog.model.enums.PostType;
import com.zou.blog.service.ArticleService;
import com.zou.blog.service.ArticleUrlConflictException;
import com.zou.blog.service.TagService;
import com.zou.blog.service.support.CommentCacheInvalidator;
import com.zou.blog.service.support.ArticleCacheRevision;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.concurrent.ThreadLocalRandom;
import com.zou.blog.util.ArchiveHtmlRenderer;
import com.zou.blog.util.QiniuImageUrl;
import com.zou.blog.util.SearchSnippetExtractor;
import com.zou.blog.util.TextUtils;

@Service
@Transactional(rollbackFor = Exception.class)
public class ArticleServiceImpl implements ArticleService {

    private static final String ARTICLES_CACHE_KEY = "'article'";
    private static final String DATE_FORMAT = "yyyy年MM月";
    private static final String ARTICLES_CACHE_NAME = "articles";
    /**
     * 搜索结果单独一个缓存区。
     *
     * <p>原先搜索结果和首页分页、文章详情、侧边栏列表挤在同一个 "articles" 缓存里，
     * 而 Caffeine 的 maximumSize=512 是按 cache name 计的：搜索关键词是用户可控的
     * 无限集合，爬虫或有人连续换词搜几百次，就会把真正的热点文章缓存整体挤出去。
     * 拆开之后两边各自有独立配额，互不影响。</p>
     */
    private static final String ARTICLE_SEARCH_CACHE_NAME = "articleSearch";
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");
    private static final Object ARTICLE_ID_LOCK = new Object();
    @Resource
    private ArticleMapper articleMapper;
    @Resource private com.zou.blog.service.image.ImageUsageIndex imageUsage;
    @Resource
    private ArticleTagMapper articleTagMapper;
    @Resource
    private ArticleCategoryMapper articleCategoryMapper;
    @Resource
    private ArticleMapperCustom articleMapperCustom;
    @Resource
    private TagMapperCustom tagMapperCustom;
    @Resource
    private CategoryMapperCustom categoryMapperCustom;
    @Resource
    private CommentsMapper commentsMapper;
    @Resource
    private TagService tagService;
    @Resource
    private CommentCacheInvalidator commentCacheInvalidator;

    /**
     * 自动生成的mapper里配置了useGeneratedKeys="true" keyProperty="id" 如重新生成请复制过去
     */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void save(Article article, String[] tagTokens, Long[] categorys) throws Exception {
        validateArticleUrl(article, false);
        // 新标签必须先落库并取得主键，之后才能保存文章及关联关系。
        Long[] tagIds = tagService.resolveTagIds(tagTokens);
        if (article.getId() == null) {
            article.setId(nextAvailableArticleId());
        }
        if (writeArticle(article, false) != 1) {
            throw new IllegalStateException("文章保存失败");
        }
        if (article.getArticleContent() != null) {
            articleMapperCustom.updateSearchText(article.getId(), org.jsoup.Jsoup.parse(article.getArticleContent()).text());
        }
        updateCategoryAndTag(article, tagIds, categorys);
        imageUsage.article(article.getId());
        ArticleCacheRevision.afterCommit();
    }

    private int writeArticle(Article article, boolean editing) {
        try { return editing ? articleMapper.updateByPrimaryKeySelective(article) : articleMapper.insert(article); }
        catch (org.springframework.dao.DuplicateKeyException duplicate) {
            if (String.valueOf(duplicate.getMostSpecificCause().getMessage()).contains("uk_article_path")) throw new ArticleUrlConflictException();
            throw duplicate;
        }
    }

    private void validateArticleUrl(Article article, boolean update) {
        String url = article.getArticleUrl();
        if (url == null || url.isEmpty()) {
            return;
        }
        ArticleExample example = new ArticleExample();
        ArticleExample.Criteria criteria = example.createCriteria().andArticleUrlEqualTo(url);
        if (update && article.getId() != null) {
            criteria.andIdNotEqualTo(article.getId());
        }
        if (articleMapper.countByExample(example) > 0) {
            // Do not prevent unrelated edits to pre-existing duplicate legacy URLs.
            Article existing = update && article.getId() != null
                    ? articleMapper.selectByPrimaryKey(article.getId()) : null;
            if (existing == null || !url.equals(existing.getArticleUrl())) {
                throw new ArticleUrlConflictException();
            }
        }
    }

    private int nextAvailableArticleId() {
        synchronized (ARTICLE_ID_LOCK) {
            for (int attempt = 0; attempt < 100; attempt++) {
                int candidate = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
                if (articleMapper.selectByPrimaryKey(candidate) == null) {
                    return candidate;
                }
            }
        }
        throw new IllegalStateException("Unable to allocate a unique article id");
    }

    private void updateCategoryAndTag(Article article, Long[] tags, Long[] categorys) {
        if (categorys != null) {
            Arrays.stream(categorys).forEach(cate -> {
                ArticleCategory articleCategory = new ArticleCategory();
                articleCategory.setArticleId(article.getId());
                articleCategory.setCategoryId(cate);
                articleCategoryMapper.insert(articleCategory);
            });
        }
        if (tags != null) {
            Arrays.stream(tags).forEach(tag -> {
                ArticleTag articleTag = new ArticleTag();
                articleTag.setArticleId(article.getId());
                articleTag.setTagId(tag);
                articleTagMapper.insert(articleTag);
            });
        }
    }

    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'findAllArticle'+#status+#post" + "}")
    public List<ArticleCustom> findAllArticle(int status, String post) {
        return articleMapperCustom.findAllArticle(status, post);
    }

    @Override
    public List<ArticleCustom> findSitemapEntries(int status) {
        return articleMapperCustom.findSitemapEntries(status);
    }

    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'findPageArticle:'+#page+':'+#limit+':'+#articleCustom.articleStatus+':'+#articleCustom.articlePost" + "}")
    public PageInfo<ArticleCustom> findPageArticle(int page, int limit, ArticleCustom articleCustom) {
        PageMethod.startPage(page, limit);
        List<ArticleCustom> lists = articleMapperCustom.findPageArticle(articleCustom);
        return new PageInfo<>(lists);
    }

    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'findHomePageArticle:'+#page+':'+#limit+':'+#articleCustom.articleStatus+':'+#articleCustom.articlePost" + "}")
    public PageInfo<ArticleCustom> findHomePageArticle(int page, int limit, ArticleCustom articleCustom) {
        PageMethod.startPage(page, limit);
        List<ArticleCustom> lists = articleMapperCustom.findHomePageArticle(articleCustom);
        return new PageInfo<>(lists);
    }

    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'Post_status'+#status+#post" + "}")
    public Integer countByStatus(Integer status, String post) {
        return articleMapperCustom.countByStatus(status, post);
    }

    @Override
    public void recycle(int id, Integer integer) throws Exception {
        articleMapperCustom.updateStatus(id, integer);
        ArticleCacheRevision.afterCommit();
    }

    @Override
    // 这里要连写文章、标签关联、分类关联、评论四张表，中途失败会留下半删状态
    // （文章没了但评论和关联行还在）。同类的 save/update 早就有事务，这里是漏加。
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void remove(int id) throws Exception {
        // 删除文章表
        articleMapper.deleteByPrimaryKey(id);
        imageUsage.article(id);
        ArticleTagExample articleTagexample = new ArticleTagExample();
        ArticleTagExample.Criteria tagCriteria = articleTagexample.createCriteria();
        tagCriteria.andArticleIdEqualTo(id);
        ArticleCategoryExample articleCategoryExample = new ArticleCategoryExample();
        ArticleCategoryExample.Criteria categoryCriteria = articleCategoryExample.createCriteria();
        categoryCriteria.andArticleIdEqualTo(id);
        // 删除分类表和标签表
        articleTagMapper.deleteByExample(articleTagexample);
        articleCategoryMapper.deleteByExample(articleCategoryExample);
        //删除相关评论
        imageUsage.removeArticleComments(id);
        commentsMapper.delete(new QueryWrapper<Comments>().eq("blog_id", id));
        commentCacheInvalidator.invalidateAfterCommit();
        ArticleCacheRevision.afterCommit();
    }

    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'findByArticleId'+#article_id" + "}")
    public ArticleCustom findByArticleId(Integer article_id) {
        return articleMapperCustom.findByArticleId(article_id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void update(Article article, String[] tagTokens, Long[] categorys) throws Exception {
        validateArticleUrl(article, true);
        // 编辑文章时同样先解析/创建标签，避免关联表写入空主键。
        Long[] tagIds = tagService.resolveTagIds(tagTokens);
        // 修改文章
        if (writeArticle(article, true) != 1) {
            throw new IllegalStateException("文章不存在或已被删除");
        }
        // 先查出关联的分类与标签
        List<Integer> tagList = tagMapperCustom.selectByarticleId(article.getId());
        List<Integer> cateList = categoryMapperCustom.selectByarticleId(article.getId());
        if (tagList != null && !tagList.isEmpty()) {
            // 然后删除
            tagMapperCustom.delete(tagList, article.getId());
        }
        if (cateList != null && !cateList.isEmpty()) {
            categoryMapperCustom.delete(cateList, article.getId());
        }
        // 再添加
        if (article.getArticleContent() != null) {
            articleMapperCustom.updateSearchText(article.getId(), org.jsoup.Jsoup.parse(article.getArticleContent()).text());
        }
        updateCategoryAndTag(article, tagIds, categorys);
        imageUsage.article(article.getId());
        ArticleCacheRevision.afterCommit();
    }

    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + ARTICLES_CACHE_KEY + "}")
    public List<ArchiveYearBo> archives() {
        // 查询文章表各个时间段的文章数量 分别为DATE->时间段 count->文章数量
        List<ArchiveBo> monthArchives = articleMapperCustom.findDateAndCount();
        List<ArchiveYearBo> yearArchives = new ArrayList<>();
        ArchiveYearBo currentYear = null;
        if (monthArchives != null && !monthArchives.isEmpty()) {
            // 归档页原本按月各查一次库：页面上列出多少个月份，就发多少条 SQL。改成
            // 一次取回全部已发布文章再在内存里分桶——findDateAndCount 用的正是
            // article_status = 0，两边过滤条件一致；整体按发布时间倒序取回，因此
            // 每个桶内的顺序与原先逐月 orderByDesc("article_newstime") 完全相同。
            Map<String, List<Article>> articlesByMonth = groupPublishedArticlesByMonth();
            for (ArchiveBo archiveBo : monthArchives) {
                String date = archiveBo.getDate();
                Calendar cal = Calendar.getInstance();
                cal.setTime(DateUtil.parse(date, DATE_FORMAT));
                String year = String.valueOf(cal.get(Calendar.YEAR));
                archiveBo.setMonth(cal.get(Calendar.MONTH) + 1);
                List<Article> articles = articlesByMonth.get(date);
                archiveBo.setArticles(articles != null ? articles : new ArrayList<Article>());

                if (currentYear == null || !year.equals(currentYear.getYear())) {
                    currentYear = new ArchiveYearBo(year);
                    yearArchives.add(currentYear);
                }
                currentYear.addMonth(archiveBo);
            }
        }
        return yearArchives;
    }

    /**
     * 一次取回全部已发布文章，按 {@code yyyy年MM月} 归入各自月份。
     *
     * <p>桶的键与 findDateAndCount 里 MySQL {@code DATE_FORMAT(article_newstime,
     * '%Y年%m月')} 产出的字符串同格式，因此归档项的 date 可以直接拿来取桶。
     * 发布时间为空的记录跳过——原先按 ge/lt 区间查询时它们同样不会命中。</p>
     */
    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'archivesHtml'" + "}")
    public String archivesHtml() {
        return ArchiveHtmlRenderer.render(archives());
    }

    private Map<String, List<Article>> groupPublishedArticlesByMonth() {
        QueryWrapper<Article> wrapper = new QueryWrapper<>();
        wrapper.eq("article_status", 0);
        wrapper.orderByDesc("article_newstime");
        //只查询所需字段，加快检索速度
        List<Article> articles = articleMapper.selectList(wrapper.select(
                "article_url", "article_title", "article_newstime", "article_views"));
        Map<String, List<Article>> grouped = new HashMap<>();
        if (articles == null) {
            return grouped;
        }
        SimpleDateFormat monthFormat = new SimpleDateFormat(DATE_FORMAT);
        for (Article article : articles) {
            Date newsTime = article.getArticleNewstime();
            if (newsTime == null) {
                continue;
            }
            String month = monthFormat.format(newsTime);
            List<Article> bucket = grouped.get(month);
            if (bucket == null) {
                bucket = new ArrayList<>();
                grouped.put(month, bucket);
            }
            bucket.add(article);
        }
        return grouped;
    }

    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'articleUrlInt'+#articleUrl" + "}")
    public int findRepeatByUrl(String articleUrl) {
        return articleMapperCustom.findRepeatByUrl(articleUrl);
    }

    @Override
    // status 是入参就必须进 key，否则用不同 status 查同一个 url 会命中错误的缓存
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'articleUrl'+#articleUrl+':'+#status" + "}")
    public ArticleCustom findByArticleUrl(String articleUrl, Integer status) {
        ArticleCustom article = articleMapperCustom.findByArticleUrl(articleUrl, status);
        if (article != null) {
            // 正文里手贴的图床原图没有处理参数，单篇能背 6~7 MB；渲染前补上。外站图（CSDN 防盗链）不带 Referer。
            // 放在缓存方法内部，重写只做一次。
            article.setArticleContent(QiniuImageUrl.externalImagesWithoutReferrer(
                    QiniuImageUrl.rewriteImages(article.getArticleContent())));
        }
        return article;
    }

    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "{'findArtileByCategory',#page,#limit,#category.categoryId,#status}" + "}")
    public PageInfo<ArticleCustom> findArtileByCategory(int page, int limit, Category category, int status) {
        PageMethod.startPage(page, limit);
        List<ArticleCustom> list = articleMapperCustom.findArtileByCategory(category, status);
        return new PageInfo<>(list);
    }

    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "{'findArtileByTag',#page,#limit,#tag.tagUrl,#status}" + "}")
    public PageInfo<ArticleCustom> findArtileByTag(Integer page, Integer limit, Tag tag, int status) {
        PageMethod.startPage(page, limit);
        List<ArticleCustom> list = articleMapperCustom.findArtileByTag(tag, status);
        return new PageInfo<>(list);
    }

    @Override
    @Cacheable(value = ARTICLE_SEARCH_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'visibleSearch:'+#keywords+':'+#page+':'+#limit" + "}")
    public PageInfo<Article> findArticleByKeywords(String keywords, Integer page, Integer limit) {
        String keyword = normalizeSearchKeyword(keywords);
        int safePage = page == null || page < 1 ? 1 : page;
        int safeLimit = limit == null || limit < 1 ? 10 : limit;
        if (keyword.length() == 0) {
            return buildArticleSearchPage(Collections.emptyList(), safePage, safeLimit, 0);
        }

        String post = PostType.POST_TYPE_POST.getValue();
        int status = ArticleStatus.PUBLISH.getStatus();
        int pageNum = safePage;
        int offset = (int) Math.min(Integer.MAX_VALUE, (long) (safePage - 1) * safeLimit);
        List<Article> articles = articleMapperCustom.searchByVisibleText(keyword, post, status, offset, safeLimit);
        long total = articles.isEmpty() ? 0 : articles.get(0).getSearchTotal();
        if (articles.isEmpty() && safePage > 1) {
            total = articleMapperCustom.countSearchByVisibleText(keyword, post, status);
            pageNum = (int) Math.max(1, (total + safeLimit - 1) / safeLimit);
            if (total > 0) articles = articleMapperCustom.searchByVisibleText(keyword, post, status, (pageNum - 1) * safeLimit, safeLimit);
        }
        attachSearchSnippets(articles, keyword);
        return buildArticleSearchPage(articles, pageNum, safeLimit, total);
    }

    /**
     * 为搜索结果补上摘要，并清空正文。
     *
     * <p>搜索页此前把每条结果的整篇正文渲染进 data-content 属性，一页十条就是
     * 几百 KB 的 HTML，只为在浏览器里截出十段约一百字的摘要。摘要窗口的算法与
     * 原前端实现一致，因此可见文字不变；正文在这里置空，不再进入页面。</p>
     *
     * <p>关键词不在正文中时回退到文章摘要，与前端原本的回退顺序相同。</p>
     */
    private void attachSearchSnippets(List<Article> articles, String keyword) {
        if (articles == null || articles.isEmpty()) {
            return;
        }
        for (Article article : articles) {
            if (article == null) {
                continue;
            }
            String snippet = SearchSnippetExtractor.extractPlain(article.getArticleContent(), keyword);
            if (TextUtils.isBlank(snippet)) {
                snippet = SearchSnippetExtractor.extract(article.getArticleSummary(), keyword);
            }
            article.setSearchSnippet(snippet);
            article.setArticleContent(null);
        }
    }

    private String normalizeSearchKeyword(String keywords) {
        if (keywords == null) {
            return "";
        }
        return WHITESPACE_PATTERN.matcher(keywords.trim()).replaceAll(" ");
    }

    private PageInfo<Article> buildArticleSearchPage(List<Article> articles, int page, int limit, long total) {
        int pages = total == 0 ? 0 : (int) ((total + limit - 1) / limit);
        int pageNum = pages == 0 ? 1 : Math.min(page, pages);
        int offset = total == 0 ? 0 : (pageNum - 1) * limit;
        List<Article> pageArticles = articles == null ? Collections.emptyList() : articles;

        PageInfo<Article> pageInfo = new PageInfo<>(pageArticles);
        pageInfo.setList(pageArticles);
        pageInfo.setPageNum(pageNum);
        pageInfo.setPageSize(limit);
        pageInfo.setSize(pageArticles.size());
        pageInfo.setStartRow(total == 0 ? 0 : offset + 1);
        pageInfo.setEndRow(offset + pageArticles.size());
        pageInfo.setTotal(total);
        pageInfo.setPages(pages);
        pageInfo.setPrePage(pageNum > 1 ? pageNum - 1 : 0);
        pageInfo.setNextPage(pageNum < pages ? pageNum + 1 : 0);
        pageInfo.setHasPreviousPage(pageNum > 1);
        pageInfo.setHasNextPage(pageNum < pages);
        pageInfo.setIsFirstPage(pageNum <= 1);
        pageInfo.setIsLastPage(pages == 0 || pageNum >= pages);
        return pageInfo;
    }

    /**
     * 浏览量自增。
     *
     * <p>刻意不加 @CacheEvict：前台每次文章浏览都会调到这里，而 articles 缓存的失效是
     * allEntries=true，等于每次浏览都把首页分页、文章详情、侧边栏列表的缓存全部清掉，
     * 整个缓存层形同虚设。浏览量本来就是近似值，容许它在下次文章写操作前略微滞后。</p>
     */
    @Override
    public void increaseArticleViews(Integer id) {
        if (id == null) {
            return;
        }
        articleMapperCustom.increaseArticleViews(id);
    }

    /**
     * 查询侧边栏文章列表（带缓存，只查询必要字段）
     *
     * @param status 文章状态
     * @param post   文章类型
     * @return 文章列表
     */
    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'sidebarArticles'+#status+#post" + "}")
    public List<ArticleCustom> findSidebarArticles(int status, String post) {
        return articleMapperCustom.findSidebarArticles(status, post);
    }

    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'hotSidebarArticles'+#status+#post+#limit" + "}")
    public List<ArticleCustom> findHotSidebarArticles(int status, String post, int limit) {
        return articleMapperCustom.findHotSidebarArticles(status, post, limit);
    }

    @Override
    @Cacheable(value = ARTICLES_CACHE_NAME, sync = true, key = "{T(com.zou.blog.service.support.ArticleCacheRevision).current(), " + "'latestSidebarArticles'+#status+#post+#limit" + "}")
    public List<ArticleCustom> findLatestSidebarArticles(int status, String post, int limit) {
        return articleMapperCustom.findLatestSidebarArticles(status, post, limit);
    }

}
