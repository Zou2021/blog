package com.zou.blog.service.impl;

import com.zou.blog.mapper.custom.CategoryMapperCustom;
import com.zou.blog.mapper.custom.TagMapperCustom;
import com.zou.blog.mapper.generator.ArticleCategoryMapper;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.mapper.generator.ArticleTagMapper;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.ArticleTag;
import com.zou.blog.service.TagService;
import com.zou.blog.service.TagValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArticleServiceImplTagResolutionTest {

    @Mock
    private ArticleMapper articleMapper;
    @Mock
    private ArticleTagMapper articleTagMapper;
    @Mock
    private ArticleCategoryMapper articleCategoryMapper;
    @Mock
    private TagMapperCustom tagMapperCustom;
    @Mock
    private CategoryMapperCustom categoryMapperCustom;
    @Mock
    private TagService tagService;

    private ArticleServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ArticleServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service, "imageUsage", org.mockito.Mockito.mock(com.zou.blog.service.image.ImageUsageIndex.class));
        ReflectionTestUtils.setField(service, "articleMapper", articleMapper);
        ReflectionTestUtils.setField(service, "articleTagMapper", articleTagMapper);
        ReflectionTestUtils.setField(service, "articleCategoryMapper", articleCategoryMapper);
        ReflectionTestUtils.setField(service, "tagMapperCustom", tagMapperCustom);
        ReflectionTestUtils.setField(service, "categoryMapperCustom", categoryMapperCustom);
        ReflectionTestUtils.setField(service, "tagService", tagService);
    }

    @Test
    void saveResolvesAndPersistsNewTagsBeforeWritingArticleAndRelation() throws Exception {
        String[] tokens = {"7", "new:Spring AI"};
        when(tagService.resolveTagIds(tokens)).thenReturn(new Long[]{7L, 88L});
        when(articleMapper.selectByPrimaryKey(anyInt())).thenReturn(null);
        when(articleMapper.insert(any(Article.class))).thenReturn(1);

        Article article = new Article();
        service.save(article, tokens, null);

        InOrder order = inOrder(tagService, articleMapper, articleTagMapper);
        order.verify(tagService).resolveTagIds(tokens);
        order.verify(articleMapper).insert(article);
        order.verify(articleTagMapper, org.mockito.Mockito.times(2)).insert(any(ArticleTag.class));

        assertTrue(article.getId() != null && article.getId() > 0);
        ArgumentCaptor<ArticleTag> relationCaptor = ArgumentCaptor.forClass(ArticleTag.class);
        verify(articleTagMapper, org.mockito.Mockito.times(2)).insert(relationCaptor.capture());
        assertEquals(article.getId(), relationCaptor.getAllValues().get(0).getArticleId());
        assertEquals(7L, relationCaptor.getAllValues().get(0).getTagId());
        assertEquals(88L, relationCaptor.getAllValues().get(1).getTagId());
    }

    @Test
    void saveDoesNotWriteArticleWhenTagResolutionFails() {
        String[] tokens = {"new:"};
        when(tagService.resolveTagIds(tokens))
                .thenThrow(new TagValidationException("标签名称不能为空"));

        TagValidationException exception = assertThrows(
                TagValidationException.class,
                () -> service.save(new Article(), tokens, null));

        assertEquals("标签名称不能为空", exception.getMessage());
        verify(articleMapper, never()).insert(any(Article.class));
        verify(articleTagMapper, never()).insert(any(ArticleTag.class));
    }

    @Test
    void updateAlsoResolvesTagsBeforeChangingArticleRelations() throws Exception {
        String[] tokens = {"new:Kotlin"};
        when(tagService.resolveTagIds(tokens)).thenReturn(new Long[]{99L});
        when(articleMapper.updateByPrimaryKeySelective(any(Article.class))).thenReturn(1);
        when(tagMapperCustom.selectByarticleId(123)).thenReturn(Collections.emptyList());
        when(categoryMapperCustom.selectByarticleId(123)).thenReturn(Collections.emptyList());

        Article article = new Article();
        article.setId(123);
        service.update(article, tokens, null);

        InOrder order = inOrder(tagService, articleMapper, articleTagMapper);
        order.verify(tagService).resolveTagIds(tokens);
        order.verify(articleMapper).updateByPrimaryKeySelective(article);
        order.verify(articleTagMapper).insert(any(ArticleTag.class));

        ArgumentCaptor<ArticleTag> relationCaptor = ArgumentCaptor.forClass(ArticleTag.class);
        verify(articleTagMapper).insert(relationCaptor.capture());
        assertEquals(123, relationCaptor.getValue().getArticleId());
        assertEquals(99L, relationCaptor.getValue().getTagId());
    }

    @Test
    void articleAndTagWritesShareRequiredTransactionAndRollbackForAnyException() throws Exception {
        Transactional articleTransaction = ArticleServiceImpl.class.getAnnotation(Transactional.class);
        Transactional tagTransaction = TagServiceImpl.class.getAnnotation(Transactional.class);
        Method saveMethod = ArticleServiceImpl.class.getMethod(
                "save", Article.class, String[].class, Long[].class);
        Method updateMethod = ArticleServiceImpl.class.getMethod(
                "update", Article.class, String[].class, Long[].class);
        Transactional saveTransaction = saveMethod.getAnnotation(Transactional.class);
        Transactional updateTransaction = updateMethod.getAnnotation(Transactional.class);

        assertEquals(Propagation.REQUIRED, articleTransaction.propagation());
        assertEquals(Propagation.REQUIRED, tagTransaction.propagation());
        assertArrayEquals(new Class<?>[]{Exception.class}, articleTransaction.rollbackFor());
        assertArrayEquals(new Class<?>[]{Exception.class}, tagTransaction.rollbackFor());
        assertEquals(Isolation.READ_COMMITTED, saveTransaction.isolation());
        assertEquals(Isolation.READ_COMMITTED, updateTransaction.isolation());
        assertArrayEquals(new Class<?>[]{Exception.class}, saveTransaction.rollbackFor());
        assertArrayEquals(new Class<?>[]{Exception.class}, updateTransaction.rollbackFor());
    }
}
