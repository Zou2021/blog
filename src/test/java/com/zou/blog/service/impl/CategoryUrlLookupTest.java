package com.zou.blog.service.impl;

import com.zou.blog.mapper.generator.CategoryMapper;
import com.zou.blog.model.domain.Category;
import com.zou.blog.model.domain.CategoryExample;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CategoryUrlLookupTest {
    @Test
    void literalPlusAndEncodedChineseUseCorrectDatabaseValues() {
        CategoryMapper mapper = mock(CategoryMapper.class);
        CategoryServiceImpl service = new CategoryServiceImpl();
        ReflectionTestUtils.setField(service, "categoryMapper", mapper);
        Category expected = new Category();
        when(mapper.selectByExample(any())).thenAnswer(invocation -> {
            CategoryExample example = invocation.getArgument(0);
            Object url = example.getOredCriteria().get(0).getAllCriteria().get(0).getValue();
            return "C++".equals(url) || "中文".equals(url)
                    ? Collections.singletonList(expected) : Collections.emptyList();
        });
        assertSame(expected, service.findByCateUrl("C++"));
        assertSame(expected, service.findByCateUrl("C%2B%2B"));
        assertSame(expected, service.findByCateUrl("%E4%B8%AD%E6%96%87"));
        assertNull(service.findByCateUrl("missing"));
        assertNull(service.findByCateUrl("bad%"));
        assertNull(service.findByCateUrl(null));
    }
}
