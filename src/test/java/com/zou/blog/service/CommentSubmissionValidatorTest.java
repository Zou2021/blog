package com.zou.blog.service;

import com.zou.blog.convert.CommentInfoConverter;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.web.controller.front.FrontCommentController;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommentSubmissionValidatorTest {
    private final ArticleMapper articles = mock(ArticleMapper.class);
    private final CommentsMapper comments = mock(CommentsMapper.class);
    private final CommentSubmissionValidator validator = new CommentSubmissionValidator();

    CommentSubmissionValidatorTest() {
        ReflectionTestUtils.setField(validator, "articleMapper", articles);
        ReflectionTestUtils.setField(validator, "commentsMapper", comments);
    }

    @Test
    void badInputDoesNotReachGeolocationConverterOrCommentWrite() {
        for (String blogId : new String[]{null, "x", "0", "2147483648"}) {
            MockHttpServletRequest request = request("1", "-1");
            if (blogId == null) request.removeParameter("blogid");
            else request.setParameter("blogid", blogId);
            assertControllerRejectsBeforeConversion(request);
        }
        MockHttpServletRequest empty = request("1", "-1");
        empty.setParameter("content", " \n ");
        assertControllerRejectsBeforeConversion(empty);
        assertControllerRejectsBeforeConversion(request("1", "n/a"));
        verifyNoInteractions(articles, comments);
    }

    @Test
    void preservesGuestbookAndValidEmojiSubmissions() {
        MockHttpServletRequest request = request("1", "-1");
        request.setParameter("content", "[:sticker:0123456789abcdef0123456789abcdef:png:]");
        assertDoesNotThrow(() -> validator.validate(request));
        verifyNoInteractions(articles, comments);
    }

    @Test
    void rejectsAbsentDraftAndClosedArticleTargets() {
        assertThrows(ResponseStatusException.class, () -> validator.validate(request("42", "-1")));
        Article article = new Article();
        article.setArticleStatus(1);
        when(articles.selectByPrimaryKey(42)).thenReturn(article);
        assertThrows(ResponseStatusException.class, () -> validator.validate(request("42", "-1")));
        article.setArticleStatus(0);
        article.setArticleComment(1);
        assertThrows(ResponseStatusException.class, () -> validator.validate(request("42", "-1")));
        article.setArticleComment(0);
        assertDoesNotThrow(() -> validator.validate(request("42", "-1")));
    }

    @Test
    void repliesMustReferenceVisibleCommentOnSamePage() {
        assertThrows(ResponseStatusException.class, () -> validator.validate(request("1", "7")));
        Comments parent = new Comments();
        parent.setBlogId(2);
        parent.setIsVisible(1);
        when(comments.selectById(7)).thenReturn(parent);
        assertThrows(ResponseStatusException.class, () -> validator.validate(request("1", "7")));
        parent.setBlogId(1);
        parent.setIsVisible(0);
        assertThrows(ResponseStatusException.class, () -> validator.validate(request("1", "7")));
        parent.setIsVisible(1);
        assertDoesNotThrow(() -> validator.validate(request("1", "7")));
    }

    private void assertControllerRejectsBeforeConversion(MockHttpServletRequest request) {
        FrontCommentController controller = new FrontCommentController();
        ReflectionTestUtils.setField(controller, "publicAiGuard", mock(PublicAiGuard.class));
        CommentInfoConverter converter = mock(CommentInfoConverter.class);
        CommentService service = mock(CommentService.class);
        ReflectionTestUtils.setField(controller, "commentSubmissionValidator", validator);
        ReflectionTestUtils.setField(controller, "commentInfoConverter", converter);
        ReflectionTestUtils.setField(controller, "commentService", service);
        assertThrows(ResponseStatusException.class, () -> controller.comments(request, 0));
        verifyNoInteractions(converter, service);
    }

    private MockHttpServletRequest request(String blogId, String parentId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("blogid", blogId);
        request.setParameter("parentId", parentId);
        request.setParameter("content", "hello");
        return request;
    }
}
