package com.zou.blog.ui;

import com.zou.blog.config.thymeleaf.dialect.ThSysDialect;
import com.zou.blog.service.weather.WeatherService;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring5.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JavaxServletWebApplication;

import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FireflyWeatherCardTest {

    @Test
    void countyLocationAndBroaderWeatherCoverageAreShownSeparately() {
        Map<String, String> weather = new HashMap<>(WeatherService.pending());
        weather.put("city", "衡阳·衡阳县");
        weather.put("sourceNote", "天气参考衡阳（市级）");
        weather.put("weather", "晴"); weather.put("weatherCode", "0"); weather.put("temperature", "23");
        Document page = render(weather);
        assertEquals("衡阳·衡阳县", page.selectFirst(".ffw-loc").text());
        assertEquals("天气参考衡阳（市级）", page.selectFirst(".weather-source-note").text());
    }

    @Test
    void readyWeatherShowsCurrentConditionsAndOneCelsiusUnitForTomorrow() {
        Map<String, String> weather = new HashMap<>(WeatherService.pending());
        weather.put("city", "衡阳");
        weather.put("weather", "多云");
        weather.put("weatherCode", "4");
        weather.put("temperature", "7");
        weather.put("reportTime", "2026-12-08 11:15:00");
        weather.put("todayLowTemperature", "4");
        weather.put("todayHighTemperature", "7");
        weather.put("tomorrowWeather", "阴");
        weather.put("tomorrowLowTemperature", "4");
        weather.put("tomorrowTemperature", "6");
        weather.put("currentHumidity", "80");
        weather.put("currentWindDirection", "西北风");
        weather.put("currentWindScale", "3");
        weather.put("tomorrowHumidity", "87");

        Document page = render(weather);
        assertNotNull(page.selectFirst("[data-weather-part=footer] .ffw"));
        assertEquals("衡阳", page.selectFirst(".ffw-loc").text());
        assertEquals("/images/weather/firefly/partly-cloudy.webp", page.selectFirst(".ffw-photo").attr("src"));
        assertEquals("7°C", page.selectFirst(".ffw-temp").text());
        assertEquals("多云 4-7°C", page.selectFirst(".ffw-condition").text());
        assertEquals("西北风 3 级", page.select(".ffw-metrics dd").get(0).text());
        assertEquals("80%", page.select(".ffw-metrics dd").get(1).text());
        assertEquals("明日预报 阴 4-6℃", page.selectFirst(".ffw-forecast").text());
        assertEquals("12月8日 · 11:15 更新", page.selectFirst(".ffw-time").text());
        assertNull(page.selectFirst(".ffw-state"));
        assertFalse(page.html().contains("th:"));

        weather.put("tomorrowLowTemperature", "-7");
        weather.put("tomorrowTemperature", "0");
        assertEquals("-7-0℃", render(weather).selectFirst(".ffw-forecast-range").text());
    }

    @Test
    void missingCurrentMetricsAndPartialForecastDoNotShowOtherDaysValues() {
        Map<String, String> weather = new HashMap<>(WeatherService.pending());
        weather.put("weather", "晴");
        weather.put("weatherCode", "0");
        weather.put("temperature", "30");
        weather.put("tomorrowWeather", "阴");
        weather.put("tomorrowLowTemperature", "21");
        weather.put("tomorrowHumidity", "87");
        weather.put("tomorrowWindScale", "2");

        Document page = render(weather);
        assertNull(page.selectFirst(".ffw-range"));
        assertNull(page.selectFirst(".ffw-forecast-range"));
        assertEquals("明日预报 阴", page.selectFirst(".ffw-forecast").text());
        assertEquals("风力 — 湿度 —", page.selectFirst(".ffw-metrics").text());
    }

    @Test
    void everyWeatherCodeGetsAnExistingBackground() {
        Map<String, String> expected = new HashMap<>();
        expected.put("0", "sunny"); expected.put("1", "clear-night"); expected.put("4", "partly-cloudy");
        expected.put("6", "partly-cloudy-night"); expected.put("9", "overcast"); expected.put("10", "shower");
        expected.put("11", "thunder"); expected.put("13", "rain"); expected.put("16", "heavy-rain"); expected.put("20", "sleet");
        expected.put("22", "snow"); expected.put("27", "dust"); expected.put("30", "fog"); expected.put("31", "haze");
        expected.put("33", "wind"); expected.put("99", "cloudy");
        for (int i = 0; i <= 39; i++) {
            String code = i == 39 ? "99" : String.valueOf(i);
            Map<String, String> weather = new HashMap<>(WeatherService.pending());
            weather.put("city", "衡阳");
            weather.put("weather", "天气");
            weather.put("weatherCode", code);
            weather.put("temperature", "20");
            String src = render(weather).selectFirst(".ffw-photo").attr("src");
            assertTrue(src.matches("/images/weather/firefly/[a-z-]+\\.webp"), code + " -> " + src);
            assertNotNull(getClass().getClassLoader().getResource("static" + src), code + " 的背景文件不存在：" + src);
            if (expected.containsKey(code)) {
                assertEquals("/images/weather/firefly/" + expected.get(code) + ".webp", src, code);
            }
        }
    }

    @Test
    void placeholderShowsLoadingAndUnavailableWeatherShowsTheReason() {
        Document loading = render(new HashMap<>(WeatherService.pending()));
        assertEquals("加载中", loading.selectFirst(".ffw-state .ffw-state-text").text());
        assertNull(loading.selectFirst(".ffw-photo"));

        Map<String, String> unavailable = new HashMap<>(WeatherService.pending());
        unavailable.put("city", "获取定位失败");
        unavailable.put("weather", "*");
        unavailable.put("temperature", "*");
        Document failed = render(unavailable);
        assertNull(failed.selectFirst(".ffw-photo"));
        assertEquals("天气暂不可用", failed.selectFirst(".ffw-state .ffw-state-text").text());
        assertEquals("获取定位失败", failed.selectFirst(".ffw-state small").text());
        assertNull(failed.selectFirst(".ffw-forecast"));
    }

    @Test
    void fireflySidebarUsesItsOwnCardsAndTheScriptAsksForTheThemesFragment() throws IOException {
        String header = TemplateResources.read("templates/themes/firefly/header.html");
        assertTrue(header.contains("id=\"footer-weather\""), "blog-weather.js 按这个 id 换内容");
        assertTrue(header.contains("~{themes/firefly/weather :: ffWeather}"));
        assertTrue(header.contains("data-ff-love=\"2000-01-01T00:00:00+08:00\""));
        assertFalse(header.contains("components/chrome :: loveTimer"), "流萤用自己的时钟卡，不再套共享计时器");

        String script = TemplateResources.read("static/js/blog-weather.js");
        assertTrue(script.contains("meta[name=\"blog-theme\"]"), "片段按主题渲染，请求地址要带上主题，别吃到别的主题的浏览器缓存");
        assertFalse(script.contains("'?theme='"), "theme 是预览参数，会写预览 Cookie");
        assertTrue(TemplateResources.read("static/js/themes/firefly.js").contains("[data-ff-love]"));
    }

    private static Document render(Map<String, String> weather) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new ThSysDialect());

        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        request.setRequestURI("/weather/fragment");
        WebContext context = new WebContext(JavaxServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), Locale.ROOT);
        context.setVariable("weather", weather);
        return Jsoup.parse(engine.process("themes/firefly/weather", context));
    }
}
