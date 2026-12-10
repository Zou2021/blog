package com.zou.blog.service.impl;

import com.zou.blog.mapper.custom.ArticleMapperCustom;
import com.zou.blog.mapper.generator.LogMapper;
import com.zou.blog.model.domain.Category;
import com.zou.blog.model.domain.Tag;
import com.zou.blog.service.ArticleService;
import com.zou.blog.service.LogService;
import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.cache.annotation.AnnotationCacheOperationSource;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.interceptor.CacheInterceptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TaxonomyAndLogCacheKeyTest {
    @AfterEach
    void clearPageHelper() { PageHelper.clearPage(); }

    @Test
    void logPaginationNoLongerCollidesAndRepeatedRequestsStillHitCache() {
        LogMapper mapper = mock(LogMapper.class);
        when(mapper.selectByExample(any())).thenReturn(Collections.emptyList());
        LogServiceImpl target = new LogServiceImpl();
        ReflectionTestUtils.setField(target, "logMapper", mapper);
        LogService service = (LogService) cached(target, "logs");
        Object first = service.findLogs(1, 11);
        Object second = service.findLogs(11, 1);
        assertNotSame(first, second);
        assertSame(first, service.findLogs(1, 11));
        verify(mapper, times(2)).selectByExample(any());
    }

    @Test
    void categoryAndTagKeysSeparatePageSizeAndPublicationStatus() {
        ArticleMapperCustom mapper = mock(ArticleMapperCustom.class);
        when(mapper.findArtileByCategory(any(), anyInt())).thenReturn(Collections.emptyList());
        when(mapper.findArtileByTag(any(), anyInt())).thenReturn(Collections.emptyList());
        ArticleServiceImpl target = new ArticleServiceImpl();
        ReflectionTestUtils.setField(target, "articleMapperCustom", mapper);
        ArticleService service = (ArticleService) cached(target, "articles");
        Category category = new Category();
        category.setCategoryUrl("java");
        Tag tag = new Tag();
        tag.setTagUrl("java");
        Object first = service.findArtileByCategory(1, 11, category, 0);
        assertNotSame(first, service.findArtileByCategory(11, 1, category, 0));
        assertNotSame(first, service.findArtileByCategory(1, 11, category, 1));
        assertSame(first, service.findArtileByCategory(1, 11, category, 0));
        Object firstTag = service.findArtileByTag(1, 11, tag, 0);
        assertNotSame(firstTag, service.findArtileByTag(11, 1, tag, 0));
        assertNotSame(firstTag, service.findArtileByTag(1, 11, tag, 1));
        assertSame(firstTag, service.findArtileByTag(1, 11, tag, 0));
        verify(mapper, times(3)).findArtileByCategory(any(), anyInt());
        verify(mapper, times(3)).findArtileByTag(any(), anyInt());
    }

    private Object cached(Object target, String name) {
        CacheInterceptor interceptor = new CacheInterceptor();
        interceptor.setCacheManager(new ConcurrentMapCacheManager(name));
        interceptor.setCacheOperationSources(new AnnotationCacheOperationSource());
        interceptor.afterPropertiesSet();
        interceptor.afterSingletonsInstantiated();
        ProxyFactory factory = new ProxyFactory(target);
        factory.addAdvice(interceptor);
        return factory.getProxy();
    }
}
