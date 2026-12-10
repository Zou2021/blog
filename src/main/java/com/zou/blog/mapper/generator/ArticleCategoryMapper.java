package com.zou.blog.mapper.generator;

import com.zou.blog.model.domain.ArticleCategory;
import com.zou.blog.model.domain.ArticleCategoryExample;
import java.util.List;

public interface ArticleCategoryMapper {
	long countByExample(ArticleCategoryExample example);

	int deleteByExample(ArticleCategoryExample example);

	int insert(ArticleCategory record);

	List<ArticleCategory> selectByExample(ArticleCategoryExample example);

}