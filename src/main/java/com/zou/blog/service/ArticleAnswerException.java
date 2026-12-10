package com.zou.blog.service;

/** A public, actionable failure from the article assistant. */
public class ArticleAnswerException extends RuntimeException {
    public ArticleAnswerException(String message) {
        super(message);
    }
}
