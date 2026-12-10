package com.zou.blog.mapper.generator;

import com.zou.blog.model.domain.ArticleTag;
import com.zou.blog.model.domain.ArticleTagExample;
import java.util.List;

public interface ArticleTagMapper {
	long countByExample(ArticleTagExample example);

	int deleteByExample(ArticleTagExample example);

	int insert(ArticleTag record);

	List<ArticleTag> selectByExample(ArticleTagExample example);

}