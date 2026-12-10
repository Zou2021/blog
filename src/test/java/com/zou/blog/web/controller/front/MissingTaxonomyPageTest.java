package com.zou.blog.web.controller.front;

import com.zou.blog.service.ArticleService;
import com.zou.blog.service.CategoryService;
import com.zou.blog.service.TagService;
import com.zou.blog.service.weather.WeatherService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MissingTaxonomyPageTest {
    @Test
    void missingCategoryAndTagReturn404WithoutWeatherOrArticleQueries() throws Exception {
        ArticleTaxonomyController controller = new ArticleTaxonomyController();
        ArticleService articles = mock(ArticleService.class);
        WeatherService weather = mock(WeatherService.class);
        ReflectionTestUtils.setField(controller, "articleService", articles);
        ReflectionTestUtils.setField(controller, "categoryService", mock(CategoryService.class));
        ReflectionTestUtils.setField(controller, "tagService", mock(TagService.class));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
        for (String path : new String[]{"/category/missing", "/category/missing/2", "/tags/missing", "/tags/missing/2"}) {
            mvc.perform(get(path)).andExpect(status().isNotFound());
        }
        verifyNoInteractions(articles, weather);
    }
}
