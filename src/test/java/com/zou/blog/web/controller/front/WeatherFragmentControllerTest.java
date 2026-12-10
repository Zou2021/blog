package com.zou.blog.web.controller.front;

import com.zou.blog.service.ArticleService;
import com.zou.blog.service.weather.WeatherService;
import com.zou.blog.util.BlogTheme;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.Map;

import static org.hamcrest.Matchers.hasEntry;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * 页面渲染不再同步等 IP 定位 + 天气接口（新访客 0.2~0.7 秒）；天气由 /weather/fragment 单独给。
 */
class WeatherFragmentControllerTest {

    @Test
    void fireflyWeatherRequestsCurrentMetrics() throws Exception {
        WeatherService weather = mock(WeatherService.class);
        Map<String, String> resolved = Collections.singletonMap("currentHumidity", "80");
        when(weather.getWeatherWithCurrentMetrics("203.0.113.9")).thenReturn(resolved);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller(weather)).build();

        mvc.perform(get("/weather/fragment").requestAttr(BlogTheme.REQUEST_ATTRIBUTE, BlogTheme.FIREFLY)
                .with(request -> { request.setRemoteAddr("203.0.113.9"); return request; }))
                .andExpect(status().isOk())
                .andExpect(view().name("themes/firefly/weather"))
                .andExpect(model().attribute("weather", sameInstance(resolved)));
    }

    @Test
    void journalWeatherUsesItsOwnTemplateAndKeepsPrivateCaching() throws Exception {
        WeatherService weather = mock(WeatherService.class);
        Map<String, String> resolved = Collections.singletonMap("city", "衡阳");
        when(weather.getWeather("203.0.113.9")).thenReturn(resolved);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller(weather)).build();
        mvc.perform(get("/weather/fragment").requestAttr(BlogTheme.REQUEST_ATTRIBUTE, BlogTheme.JOURNAL)
                .with(request -> { request.setRemoteAddr("203.0.113.9"); return request; }))
                .andExpect(status().isOk())
                .andExpect(view().name("themes/journal/weather"))
                .andExpect(header().string("Cache-Control", "private, max-age=600"))
                .andExpect(model().attribute("weather", sameInstance(resolved)));
    }

    @Test
    void pagesRenderAPlaceholderInsteadOfWaitingForTheWeatherLookup() throws Exception {
        WeatherService weather = mock(WeatherService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller(weather)).build();

        mvc.perform(get("/archives"))
                .andExpect(status().isOk())
                .andExpect(view().name("themes/pinghsu/archives"))
                .andExpect(model().attribute("weather", hasEntry("weather", "获取中")))
                .andExpect(model().attribute("weather", hasEntry("temperature", "--")));

        verifyNoInteractions(weather);
    }

    @Test
    void fragmentLooksUpTheVisitorAndIsPrivatelyCacheable() throws Exception {
        WeatherService weather = mock(WeatherService.class);
        Map<String, String> resolved = Collections.singletonMap("city", "衡阳");
        when(weather.getWeather("203.0.113.9")).thenReturn(resolved);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller(weather)).build();

        mvc.perform(get("/weather/fragment").with(request -> {
                    request.setRemoteAddr("203.0.113.9");
                    return request;
                }))
                .andExpect(status().isOk())
                .andExpect(view().name("themes/pinghsu/weather"))
                // 换页不重复请求，但天气按访客定位，不能进共享缓存
                .andExpect(header().string("Cache-Control", "private, max-age=600"))
                .andExpect(model().attribute("weather", sameInstance(resolved)));
    }

    private static IndexController controller(WeatherService weather) {
        IndexController controller = new IndexController();
        ReflectionTestUtils.setField(controller, "weatherService", weather);
        ReflectionTestUtils.setField(controller, "articleService", mock(ArticleService.class));
        return controller;
    }
}
