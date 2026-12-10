package com.zou.blog.ui;

import com.zou.blog.config.thymeleaf.dialect.ThSysDialect;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 2026-09-25：页面不再同步等 IP 定位 + 天气接口（新访客 0.2~0.7 秒），先出占位，
 * 浏览器加载后取 /weather/fragment 换成真实天气。锁住这条链路的各个环节。
 */
class WeatherDeferredLoadingContractTest {

    @Test
    void bothWidgetsShareOneTemplateAndPagesOnlyKeepTheContainers() throws IOException {
        String weather = TemplateResources.read("templates/themes/pinghsu/weather.html");
        assertTrue(weather.contains("data-weather-part=\"home\""));
        assertTrue(weather.contains("th:fragment=\"homeWeather\""));
        assertTrue(weather.contains("data-weather-part=\"footer\""));
        assertTrue(weather.contains("th:fragment=\"footerWeather\""));

        String index = TemplateResources.read("templates/themes/pinghsu/index.html");
        assertTrue(index.contains("id=\"home-weather\""), "首页卡片容器要留在页面里，事件绑定不受内容替换影响");
        assertTrue(index.contains("th:replace=\"~{themes/pinghsu/weather :: homeWeather}\""));
        assertFalse(index.contains("th:switch=\"${weather"), "天气分支只在 weather.html 维护");

        String footer = TemplateResources.read("templates/themes/pinghsu/footer.html");
        assertTrue(footer.contains("id=\"footer-weather\""));
        assertTrue(footer.contains("th:replace=\"~{themes/pinghsu/weather :: footerWeather}\""));
        assertFalse(footer.contains("th:switch=\"${weather"));
        assertTrue(footer.contains("@{/js/blog-weather.js}"), "页脚在所有页面上，脚本从这里带进去");
    }

    @Test
    void scriptSwapsTheContainersContentAndTheHomeCardRelocatesItsDetailPanel() throws IOException {
        String script = TemplateResources.read("static/js/blog-weather.js");
        assertTrue(script.contains("fetch('/weather/fragment'"));
        assertTrue(script.contains("credentials: 'same-origin'"));
        assertTrue(script.contains("'[data-weather-part=\"' + part + '\"]'"));
        assertTrue(script.contains("target.innerHTML = source.innerHTML"), "只换容器内容，外层节点不动");
        assertTrue(script.contains("'blog:weather-loaded'"));

        // 首页卡片的展开/收起在页面脚本里绑定；内容换掉后明细节点是新的，不能拿着旧引用
        String home = TemplateResources.read("static/js/home.js");
        int setter = home.indexOf("function setWeatherExpanded(expanded)");
        int lookup = home.indexOf("document.getElementById('home-weather-detail')", setter);
        assertTrue(setter >= 0 && lookup > setter && lookup < home.indexOf("}", lookup) + 200,
                "明细节点要在 setWeatherExpanded 里现查");
        assertTrue(home.contains("document.addEventListener('blog:weather-loaded'"));
    }

    @Test
    void fragmentTemplateRendersBothPartsForTheEndpoint() {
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
        Map<String, String> weather = new HashMap<>();
        weather.put("weatherCode", "4");
        weather.put("weather", "多云");
        weather.put("temperature", "28");
        weather.put("city", "衡阳·衡阳县");
        weather.put("sourceNote", "天气参考衡阳（市级）");
        weather.put("reportTime", "2026-09-25 10:00:00");
        weather.put("tomorrowWeather", "小雨");
        weather.put("tomorrowLowTemperature", "22");
        weather.put("tomorrowTemperature", "30");
        context.setVariable("weather", weather);

        Document rendered = Jsoup.parse(engine.process("themes/pinghsu/weather", context));

        assertNotNull(rendered.selectFirst("[data-weather-part=home] .home-widget-weather-now"));
        assertNotNull(rendered.selectFirst("[data-weather-part=home] #home-weather-detail"));
        assertEquals("/images/weather/seniverse/light/4@2x.png",
                rendered.selectFirst("[data-weather-part=home] img.home-weather-symbol-image-light").attr("src"));
        assertNotNull(rendered.selectFirst("[data-weather-part=footer] .weather-today .weather-icon.cloudy"));
        assertNotNull(rendered.selectFirst("[data-weather-part=footer] .weather-tomorrow-icon.rainy"));
        assertTrue(rendered.selectFirst("[data-weather-part=footer]").text().contains("衡阳·衡阳县"));
        assertEquals("天气参考衡阳（市级）", rendered.selectFirst("[data-weather-part=home] .weather-source-note").text());
        assertEquals("天气参考衡阳（市级）", rendered.selectFirst("[data-weather-part=footer] .weather-source-note").text());
        assertFalse(rendered.html().contains("th:"), "片段模板里不能残留没处理的 th: 属性");
    }
}
