package com.zou.blog.service;

import com.zou.blog.model.domain.ArticleCustom;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArticleAiContextServiceTest {

    @Mock
    private ArticleService articleService;

    @Mock
    private ArticleContextFormatter formatter;

    @Test
    void reusesTheNormalizedContextUntilTheArticleVersionChanges() {
        ArticleCustom first = article(7, 1000L, "第一版");
        ArticleCustom updated = article(7, 2000L, "第二版");
        when(articleService.findByArticleId(7)).thenReturn(first, first, updated);
        when(formatter.format(first)).thenReturn("第一版完整正文");
        when(formatter.format(updated)).thenReturn("第二版完整正文");

        ArticleAiContextService service = new ArticleAiContextService();
        ReflectionTestUtils.setField(service, "articleService", articleService);
        ReflectionTestUtils.setField(service, "articleContextFormatter", formatter);

        ArticleAiContextService.ArticleAiContext firstLoad = service.load(7);
        ArticleAiContextService.ArticleAiContext cachedLoad = service.load(7);
        ArticleAiContextService.ArticleAiContext updatedLoad = service.load(7);

        assertSame(firstLoad, cachedLoad);
        assertEquals("第一版完整正文", firstLoad.getContent());
        assertEquals("第二版完整正文", updatedLoad.getContent());
        verify(formatter, times(1)).format(first);
        verify(formatter, times(1)).format(updated);
    }

    @Test
    void refusesToExposeDraftArticleContent() {
        ArticleCustom draft = article(8, 1000L, "尚未发布的正文");
        draft.setArticleStatus(1);
        when(articleService.findByArticleId(8)).thenReturn(draft);

        ArticleAiContextService service = new ArticleAiContextService();
        ReflectionTestUtils.setField(service, "articleService", articleService);
        ReflectionTestUtils.setField(service, "articleContextFormatter", formatter);

        assertThrows(IllegalArgumentException.class, () -> service.load(8));
    }

    private ArticleCustom article(int id, long updatedAt, String markdown) {
        ArticleCustom article = new ArticleCustom();
        article.setId(id);
        article.setArticleTitle("缓存测试");
        article.setArticleContentMd(markdown);
        article.setArticleStatus(0);
        article.setArticleUpdatetime(new Date(updatedAt));
        return article;
    }
}
