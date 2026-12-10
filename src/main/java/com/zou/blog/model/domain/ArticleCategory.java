package com.zou.blog.model.domain;

import java.io.Serializable;

public class ArticleCategory implements Serializable {
	private Integer articleId;

	private Long categoryId;

	public Integer getArticleId() {
		return articleId;
	}

	public void setArticleId(Integer articleId) {
		this.articleId = articleId;
	}

	public Long getCategoryId() {
		return categoryId;
	}

	public void setCategoryId(Long categoryId) {
		this.categoryId = categoryId;
	}
}