package com.zou.blog.service.impl;

import com.zou.blog.mapper.generator.ArticleCategoryMapper;
import com.zou.blog.mapper.generator.CategoryMapper;
import com.zou.blog.model.domain.ArticleCategoryExample;
import com.zou.blog.model.domain.Category;
import com.zou.blog.model.domain.CategoryExample;
import com.zou.blog.service.CategoryService;
import com.zou.blog.service.support.CommentCacheInvalidator;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.List;

@Service
@Transactional(rollbackFor = RuntimeException.class)
public class CategoryServiceImpl implements CategoryService {
    private static final String CATEGORYS_CACHE_KEY = "'category'";
    private static final String CATEGORYS_CACHE_NAME = "categorys";
    /**
     * 文章列表缓存里存着 GROUP_CONCAT 出来的 categorysName，分类改名或删除后必须一并失效，
     * 否则前台最多还会显示旧分类直到 30 分钟 TTL 到期。
     */
    private static final String ARTICLES_CACHE_NAME = CommentCacheInvalidator.ARTICLES_CACHE_NAME;

    @Resource
    private CategoryMapper categoryMapper;

    @Resource
    private ArticleCategoryMapper articleCategoryMapper;

    @Override
    @Cacheable(value = CATEGORYS_CACHE_NAME, key = CATEGORYS_CACHE_KEY)
    public List<Category> findCategory() {
        return categoryMapper.selectByExample(null);
    }

    @Override
    public Category findByCategoryId(int categoryId) {
        return categoryMapper.selectByPrimaryKey(categoryId);
    }

    @Override
    @CacheEvict(value = CATEGORYS_CACHE_NAME, allEntries = true, beforeInvocation = true)
    public void save(Category category) throws Exception {
        categoryMapper.insert(category);
    }

    @Override
    @CacheEvict(value = {CATEGORYS_CACHE_NAME, ARTICLES_CACHE_NAME}, allEntries = true, beforeInvocation = true)
    public void update(Category category) throws Exception {
        categoryMapper.updateByPrimaryKeySelective(category);
    }

    @Override
    @CacheEvict(value = {CATEGORYS_CACHE_NAME, ARTICLES_CACHE_NAME}, allEntries = true, beforeInvocation = true)
    public void delete(int categoryId) throws Exception {
        categoryMapper.deleteByPrimaryKey(categoryId);
        // mayday_article_category 上没有外键，只删主表会把关联行留成孤儿。
        // 类级已有 @Transactional，两条删除在同一事务内。
        ArticleCategoryExample relationExample = new ArticleCategoryExample();
        relationExample.createCriteria().andCategoryIdEqualTo((long) categoryId);
        articleCategoryMapper.deleteByExample(relationExample);
    }

    @Override
    public Category findByCateUrl(String cateUrl) {
        if (cateUrl == null) {
            return null;
        }
        Category exact = findExactUrl(cateUrl);
        if (exact != null) {
            return exact;
        }
        try {
            // Path '+' is literal; retain support for older clients passing encoded paths.
            String decoded = java.net.URLDecoder.decode(cateUrl.replace("+", "%2B"), "UTF-8");
            return decoded.equals(cateUrl) ? null : findExactUrl(decoded);
        } catch (Exception e) {
            return null;
        }
    }

    private Category findExactUrl(String cateUrl) {
        CategoryExample categoryExample = new CategoryExample();
        CategoryExample.Criteria criteria = categoryExample.createCriteria();
        criteria.andCategoryUrlEqualTo(cateUrl);
        categoryExample.setOrderByClause("category_id ASC");
        List<Category> categories = categoryMapper.selectByExample(categoryExample);
        if (categories != null && !categories.isEmpty()) {
            return categories.get(0);
        }
        return null;
    }
}
