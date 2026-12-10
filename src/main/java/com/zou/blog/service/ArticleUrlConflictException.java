package com.zou.blog.service;

public class ArticleUrlConflictException extends IllegalArgumentException {
    public ArticleUrlConflictException() {
        super("路径已存在");
    }
}
