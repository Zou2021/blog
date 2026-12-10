package com.zou.blog.model.dto;

import java.io.Serializable;
import java.util.List;

import com.zou.blog.model.domain.Article;

public class ArchiveBo implements Serializable {

	/**
	 * 
	 */
	private static final long serialVersionUID = 5838966077062702007L;
	private String date;
	private int month;
	private List<Article> articles;

	public String getDate() {
		return date;
	}

	public void setDate(String date) {
		this.date = date;
	}

	public int getMonth() {
		return month;
	}

	public void setMonth(int month) {
		this.month = month;
	}

	public List<Article> getArticles() {
		return articles;
	}

	public void setArticles(List<Article> articles) {
		this.articles = articles;
	}

	public int getArticleCount() {
		return articles == null ? 0 : articles.size();
	}
}
