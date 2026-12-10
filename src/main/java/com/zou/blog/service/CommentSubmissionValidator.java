package com.zou.blog.service;

import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.enums.ArticleStatus;
import com.zou.blog.model.enums.CommentAuditStatus;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;

/** Reject invalid targets before geolocation and asynchronous moderation incur work. */
@Component
public class CommentSubmissionValidator {
    @Resource
    private ArticleMapper articleMapper;
    @Resource
    private CommentsMapper commentsMapper;

    public void validate(HttpServletRequest request) {
        int blogId = parseId(request.getParameter("blogid"));
        int parentId = parseId(request.getParameter("parentId"));
        String content = request.getParameter("content");
        if (blogId < 1 || (parentId != -1 && parentId < 1)) {
            throw invalid("评论目标无效");
        }
        if (content == null || content.trim().isEmpty()) {
            throw invalid("评论内容不能为空");
        }
        // The links/guestbook page deliberately shares the historical blogId=1.
        if (blogId != 1) {
            Article article = articleMapper.selectByPrimaryKey(blogId);
            if (article == null || !Integer.valueOf(ArticleStatus.PUBLISH.getStatus()).equals(article.getArticleStatus())
                    || Integer.valueOf(1).equals(article.getArticleComment())) {
                throw invalid("文章不存在或未开放评论");
            }
        }
        if (parentId != -1) {
            Comments parent = commentsMapper.selectById(parentId);
            if (parent == null || !Integer.valueOf(blogId).equals(parent.getBlogId())
                    || !CommentAuditStatus.isVisible(parent.getIsVisible())) {
                throw invalid("回复的评论不存在或不可见");
            }
        }
    }

    private int parseId(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw invalid("评论目标无效");
        }
    }

    private ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
