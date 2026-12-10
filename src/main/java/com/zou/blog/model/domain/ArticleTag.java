package com.zou.blog.model.domain;

import java.io.Serializable;

public class ArticleTag implements Serializable {
	private Integer articleId;

	private Long tagId;

	public Integer getArticleId() {
		return articleId;
	}

	public void setArticleId(Integer articleId) {
		this.articleId = articleId;
	}

	public Long getTagId() {
		return tagId;
	}

	public void setTagId(Long tagId) {
		this.tagId = tagId;
	}
}