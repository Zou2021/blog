package com.zou.blog.service.impl;

import com.zou.blog.mapper.custom.CategoryMapperCustom;
import com.zou.blog.mapper.custom.TagMapperCustom;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.ArticleExample;
import com.zou.blog.service.ArticleUrlConflictException;
import com.zou.blog.service.TagService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ArticleUrlConflictTest {
    private final ArticleMapper mapper = mock(ArticleMapper.class);
    private final TagService tags = mock(TagService.class);
    private final ArticleServiceImpl service = new ArticleServiceImpl();

    ArticleUrlConflictTest() {
        org.springframework.test.util.ReflectionTestUtils.setField(service, "imageUsage", org.mockito.Mockito.mock(com.zou.blog.service.image.ImageUsageIndex.class));
        ReflectionTestUtils.setField(service, "articleMapper", mapper);
        ReflectionTestUtils.setField(service, "tagService", tags);
        ReflectionTestUtils.setField(service, "tagMapperCustom", mock(TagMapperCustom.class));
        ReflectionTestUtils.setField(service, "categoryMapperCustom", mock(CategoryMapperCustom.class));
        when(mapper.updateByPrimaryKeySelective(any())).thenReturn(1);
        when(mapper.insert(any())).thenReturn(1);
    }

    @Test
    void editCannotMoveArticleIntoAnotherExistingUrlBeforeAnyWrites() {
        when(mapper.countByExample(any())).thenReturn(1L);
        when(mapper.selectByPrimaryKey(7)).thenReturn(article("old-url"));
        assertThrows(ArticleUrlConflictException.class, () -> service.update(article("taken"), null, null));
        verify(mapper, never()).updateByPrimaryKeySelective(any());
        verifyNoInteractions(tags);
        ArgumentCaptor<ArticleExample> query = ArgumentCaptor.forClass(ArticleExample.class);
        verify(mapper).countByExample(query.capture());
        assertEquals("taken", query.getValue().getOredCriteria().get(0).getAllCriteria().get(0).getValue());
        assertEquals(7, query.getValue().getOredCriteria().get(0).getAllCriteria().get(1).getValue());
    }

    @Test
    void generatedOrExplicitNewUrlAlsoGetsFinalServiceLevelConflictCheck() {
        when(mapper.countByExample(any())).thenReturn(1L);
        assertThrows(ArticleUrlConflictException.class, () -> service.save(article("taken"), null, null));
        verify(mapper, never()).insert(any());
        verifyNoInteractions(tags);
    }

    @Test
    void preservesExistingNumericUrlsAndUnchangedHistoricalDuplicates() throws Exception {
        Article numeric = article("12345");
        service.update(numeric, null, null);
        assertEquals("12345", numeric.getArticleUrl());
        when(mapper.countByExample(any())).thenReturn(1L);
        when(mapper.selectByPrimaryKey(7)).thenReturn(article("legacy"));
        Article legacy = article("legacy");
        service.update(legacy, null, null);
        verify(mapper).updateByPrimaryKeySelective(legacy);
    }

    private Article article(String url) {
        Article article = new Article();
        article.setId(7);
        article.setArticleUrl(url);
        return article;
    }
}
