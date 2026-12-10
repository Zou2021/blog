package com.zou.blog.ui;

import com.zou.blog.service.weather.WeatherClient;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatherWidgetIconContractTest {

    @Test
    void widgetUsesTheOfficialWeatherCodeDrivenThemeIcons() throws IOException {
        // 小组件内容 2026-09-25 起在 weather.html（页面与 /weather/fragment 共用）
        String template = readResource("templates/themes/pinghsu/weather.html");

        assertTrue(template.contains("data-weather-code=${weather['weatherCode']}"));
        assertTrue(template.contains("/images/weather/seniverse/light/"));
        assertTrue(template.contains("/images/weather/seniverse/dark/"));
        assertTrue(template.contains("home-weather-symbol-image-light"));
        assertTrue(template.contains("home-weather-symbol-image-dark"));
        assertTrue(template.contains("role=\"img\""));
    }

    @Test
    void iconSwitchesAssetsWithTheBlogTheme() throws IOException {
        String stylesheet = readResource("static/css/airjournal.css");

        assertTrue(stylesheet.contains(".home-weather-symbol-image-dark"));
        assertTrue(stylesheet.contains("html[data-blog-theme=\"dark\"] .home-weather-symbol-image-light"));
        assertTrue(stylesheet.contains("html[data-blog-theme=\"dark\"] .home-weather-symbol-image-dark"));
    }

    @Test
    void widgetContainsRealCurrentDetailsAndTomorrowForecast() throws IOException {
        String template = readResource("templates/themes/pinghsu/weather.html");
        String weatherClient = readSource("com/zou/blog/service/weather/WeatherClient.java");

        assertTrue(template.contains("home-weather-detail-reveal"));
        assertTrue(template.contains("weather['todayLowTemperature']"));
        assertTrue(template.contains("weather['todayHighTemperature']"));
        assertTrue(template.contains("weather['tomorrowHumidity']"));
        assertTrue(template.contains("weather['tomorrowPrecipitation']"));
        assertTrue(template.contains("weather['tomorrowWindDirection']"));
        assertTrue(template.contains("weather['tomorrowWindScale']"));
        assertTrue(template.contains("weather['tomorrowWeather']"));
        assertTrue(template.contains("weather['tomorrowLowTemperature']"));
        assertTrue(template.contains("weather['tomorrowTemperature']"));
        assertTrue(weatherClient.contains("value(today, \"low\")"));
        assertTrue(weatherClient.contains("value(today, \"high\")"));
        assertTrue(weatherClient.contains("value(tomorrow, \"humidity\")"));
        assertTrue(weatherClient.contains("precipitationPercent(tomorrow)"));
        assertTrue(weatherClient.contains("parsed <= 1D ? parsed * 100D : parsed"));
        assertTrue(weatherClient.contains("value(tomorrow, \"wind_direction\")"));
        assertTrue(weatherClient.contains("value(tomorrow, \"wind_scale\")"));
    }

    @Test
    void precipitationFractionIsRenderedAsAnActualPercentage() throws Exception {
        WeatherClient weatherClient = new WeatherClient(null, null, "", "", "", "");
        Method formatter = WeatherClient.class.getDeclaredMethod("precipitationPercent", Map.class);
        formatter.setAccessible(true);

        Map<String, Object> forecast = new HashMap<>();
        forecast.put("precip", "0.42");
        assertEquals("42", formatter.invoke(weatherClient, forecast));

        forecast.put("precip", "42");
        assertEquals("42", formatter.invoke(weatherClient, forecast));

        forecast.remove("precip");
        assertEquals("*", formatter.invoke(weatherClient, forecast));
    }

    @Test
    void bothThemePacksContainEveryOfficialWeatherCode() {
        IntStream.concat(IntStream.rangeClosed(0, 38), IntStream.of(99))
                .forEach(code -> {
                    assertTrue(resourceExists("static/images/weather/seniverse/light/" + code + "@2x.png"));
                    assertTrue(resourceExists("static/images/weather/seniverse/dark/" + code + "@2x.png"));
                });
    }

    private boolean resourceExists(String path) {
        try (InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path)) {
            return input != null;
        } catch (IOException ignored) {
            return false;
        }
    }

    private String readResource(String path) throws IOException {
        InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(path);
        if (input == null) {
            throw new IOException("Missing test resource: " + path);
        }

        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private String readSource(String path) throws IOException {
        java.nio.file.Path source = java.nio.file.Paths.get("src/main/java").resolve(path);
        return new String(java.nio.file.Files.readAllBytes(source), StandardCharsets.UTF_8);
    }
}
