package com.zou.blog.web.controller.front;

import com.github.pagehelper.PageInfo;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.enums.ArticleStatus;
import com.zou.blog.model.enums.PostType;
import com.zou.blog.service.ArticleService;
import com.zou.blog.service.CategoryService;
import com.zou.blog.service.CommentService;
import com.zou.blog.util.BlogTheme;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class IndexBannerControllerTest {
    private final IndexController controller = new IndexController();
    private final ArticleService articles = mock(ArticleService.class);
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    IndexBannerControllerTest() {
        ReflectionTestUtils.setField(controller, "articleService", articles);
        ReflectionTestUtils.setField(controller, "commentService", mock(CommentService.class));
        CategoryService categories = mock(CategoryService.class);
        when(categories.findCategory()).thenReturn(Collections.emptyList());
        ReflectionTestUtils.setField(controller, "categoryService", categories);
        request.setAttribute(BlogTheme.REQUEST_ATTRIBUTE, BlogTheme.FIREFLY);
    }

    @Test
    void firstPageUsesLatestPublishedPostInsteadOfMostRecentlyUpdatedCard() {
        homePage(1, article("/edited-older-post.jpg"));
        latestPost(article("/newest-post.jpg"));

        controller.index(model, request);

        assertThat(model.get("homeBannerCover")).isEqualTo("/newest-post.jpg");
    }

    @Test
    void latestPostWithoutCoverLeavesHomeBannerToUseItsFallback() {
        homePage(1, article("/edited-older-post.jpg"));
        latestPost(article(null));

        controller.index(model, request);

        assertThat(model.get("homeBannerCover")).isNull();
    }

    @Test
    void pagedListingDoesNotLoadHomeBanner() {
        homePage(2, article("/another-post.jpg"));

        controller.index(model, 2, request);

        assertThat(model.get("homeBannerCover")).isNull();
        verify(articles).findHomePageArticle(eq(2), anyInt(), any());
        verifyNoMoreInteractions(articles);
    }

    private void latestPost(ArticleCustom latest) {
        when(articles.findLatestSidebarArticles(ArticleStatus.PUBLISH.getStatus(), PostType.POST_TYPE_POST.getValue(), 1))
                .thenReturn(Collections.singletonList(latest));
    }

    private void homePage(int page, ArticleCustom article) {
        PageInfo<ArticleCustom> info = new PageInfo<>(Collections.singletonList(article));
        info.setPageNum(page);
        when(articles.findHomePageArticle(eq(page), anyInt(), any())).thenReturn(info);
    }

    private ArticleCustom article(String cover) {
        ArticleCustom article = new ArticleCustom();
        article.setArticleThumbnail(cover);
        return article;
    }
}
