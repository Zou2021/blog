package com.zou.blog.web.controller.admin;

import com.zou.blog.model.domain.Article;
import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.service.ArticleService;
import com.zou.blog.service.TagValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import javax.servlet.http.HttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;

@ExtendWith(MockitoExtension.class)
class ArticleControllerTagValidationTest {

    @Mock
    private ArticleService articleService;
    @Mock
    private HttpServletRequest request;

    private ArticleController controller;

    @BeforeEach
    void setUp() {
        controller = new ArticleController();
        ReflectionTestUtils.setField(controller, "articleService", articleService);
    }

    @Test
    void articleSaveReturnsTagValidationMessageInsteadOfGenericFailure() throws Exception {
        Article article = new Article();
        article.setId(10);
        article.setArticleTitle("测试文章");
        String[] tagTokens = {"new:Linux"};
        doThrow(new TagValidationException("标签名称“Linux”已存在"))
                .when(articleService).update(any(Article.class), eq(tagTokens), isNull());

        JsonResult result = controller.save(article, tagTokens, null, request);

        assertFalse(result.isFlag());
        assertEquals("标签名称“Linux”已存在", result.getMsg());
    }
}
