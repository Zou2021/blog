package com.zou.blog.service.weather;

import java.nio.charset.StandardCharsets;

import com.github.benmanes.caffeine.cache.Ticker;
import com.zou.blog.config.WeatherCacheProperties;
import com.zou.blog.model.dto.IpLocationResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WeatherServiceTest {

    @Test
    void fireflyFillsMissingMetricsAndSharesTheGridCacheAcrossLocations() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("203.0.113.8")).thenReturn(location("衡阳", "26.895", "112.615"));
        when(client.resolveLocation("203.0.113.9")).thenReturn(location("衡阳", "26.901", "112.619"));
        Map<String, String> current = currentWeather();
        current.put("currentHumidity", "81");
        when(client.fetchCurrentWeather(anyString())).thenReturn(current);
        when(client.fetchForecastWeather(anyString())).thenReturn(forecastWeather());
        Map<String, String> metrics = new HashMap<>();
        metrics.put("currentWindDirection", "北");
        metrics.put("currentWindScale", "3");
        metrics.put("currentHumidity", "74");
        when(client.fetchCurrentMetrics(eq("27.0:112.5"), any(Instant.class))).thenReturn(metrics);
        WeatherService service = new WeatherService(client, properties(), new MutableTicker());

        assertThat(service.getWeatherWithCurrentMetrics("203.0.113.8"))
                .containsEntry("currentWindScale", "3")
                .containsEntry("currentHumidity", "81")
                .containsEntry("tomorrowTemperature", "33");
        assertThat(service.getWeatherWithCurrentMetrics("203.0.113.9"))
                .containsEntry("currentWindDirection", "北");
        assertThat(service.getWeather("203.0.113.8")).containsEntry("currentWindScale", "*");
        verify(client, times(1)).fetchCurrentMetrics(eq("27.0:112.5"), any(Instant.class));
    }

    @Test
    void fallbackFailureKeepsTheForecastAndRetriesAfterNegativeTtl() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation(anyString())).thenReturn(location("衡阳", "26.9", "112.6"));
        when(client.fetchCurrentWeather(anyString())).thenReturn(currentWeather());
        when(client.fetchForecastWeather(anyString())).thenReturn(forecastWeather());
        when(client.fetchCurrentMetrics(eq("27.0:112.5"), any(Instant.class)))
                .thenThrow(new org.springframework.web.client.ResourceAccessException("timeout"))
                .thenReturn(Collections.singletonMap("currentHumidity", "70"));
        MutableTicker ticker = new MutableTicker();
        WeatherService service = new WeatherService(client, properties(), ticker);

        assertThat(service.getWeatherWithCurrentMetrics("203.0.113.8"))
                .containsEntry("temperature", "30")
                .containsEntry("tomorrowTemperature", "33")
                .containsEntry("currentHumidity", "*");
        assertThat(service.getWeatherWithCurrentMetrics("203.0.113.8")).containsEntry("currentHumidity", "*");
        verify(client, times(1)).fetchCurrentMetrics(eq("27.0:112.5"), any(Instant.class));

        ticker.advance(Duration.ofSeconds(2));
        assertThat(service.getWeatherWithCurrentMetrics("203.0.113.8")).containsEntry("currentHumidity", "70");
    }

    @Test
    void productionConstructorIsExplicitlyInjectableWhenTestConstructorAlsoExists() throws Exception {
        assertThat(WeatherService.class
                .getConstructor(WeatherClient.class, WeatherCacheProperties.class)
                .isAnnotationPresent(Autowired.class)).isTrue();
    }

    private ExecutorService executor;

    @AfterEach
    void stopExecutor() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentRequestsForTheSameIpShareOneLocationAndWeatherLoad() throws Exception {
        WeatherClient client = mock(WeatherClient.class);
        AtomicInteger locationLoads = new AtomicInteger();
        AtomicInteger weatherLoads = new AtomicInteger();
        WeatherLocation location = cityLocation("上海");
        when(client.resolveLocation("203.0.113.8")).thenAnswer(invocation -> {
            locationLoads.incrementAndGet();
            Thread.sleep(75L);
            return location;
        });
        when(client.fetchCurrentWeather("上海")).thenAnswer(invocation -> {
            weatherLoads.incrementAndGet();
            Thread.sleep(75L);
            return currentWeather();
        });
        when(client.fetchForecastWeather("上海")).thenReturn(forecastWeather());

        WeatherService service = new WeatherService(client, properties(), new MutableTicker());
        int requestCount = 16;
        CountDownLatch ready = new CountDownLatch(requestCount);
        CountDownLatch start = new CountDownLatch(1);
        executor = Executors.newFixedThreadPool(requestCount);
        List<Future<Map<String, String>>> responses = new ArrayList<>();
        for (int index = 0; index < requestCount; index++) {
            responses.add(executor.submit(() -> {
                ready.countDown();
                start.await(2, TimeUnit.SECONDS);
                return service.getWeather("203.0.113.8");
            }));
        }

        assertThat(ready.await(2, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        for (Future<Map<String, String>> response : responses) {
            assertThat(response.get(3, TimeUnit.SECONDS).get("city")).isEqualTo("上海");
        }

        assertThat(locationLoads).hasValue(1);
        assertThat(weatherLoads).hasValue(1);
        verify(client, times(1)).resolveLocation("203.0.113.8");
        verify(client, times(1)).fetchCurrentWeather("上海");
        verify(client, times(1)).fetchForecastWeather("上海");
    }

    @Test
    void successfulEntriesReloadOnlyAfterTheirTtl() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation(anyString())).thenReturn(cityLocation("杭州"));
        when(client.fetchCurrentWeather("杭州")).thenReturn(currentWeather());
        when(client.fetchForecastWeather("杭州")).thenReturn(forecastWeather());
        MutableTicker ticker = new MutableTicker();
        WeatherCacheProperties properties = properties();
        properties.setLocationTtl(Duration.ofSeconds(1));
        properties.setWeatherTtl(Duration.ofSeconds(1));
        WeatherService service = new WeatherService(client, properties, ticker);

        service.getWeather("198.51.100.7");
        ticker.advance(Duration.ofMillis(999));
        service.getWeather("198.51.100.7");
        verify(client, times(1)).resolveLocation("198.51.100.7");
        verify(client, times(1)).fetchCurrentWeather("杭州");
        verify(client, times(1)).fetchForecastWeather("杭州");

        ticker.advance(Duration.ofMillis(2));
        service.getWeather("198.51.100.7");
        verify(client, times(2)).resolveLocation("198.51.100.7");
        verify(client, times(2)).fetchCurrentWeather("杭州");
        verify(client, times(2)).fetchForecastWeather("杭州");
    }

    @Test
    void failedLocationUsesShortNegativeCacheAndThenRetries() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("192.0.2.9")).thenReturn(null, cityLocation("苏州"));
        when(client.fetchCurrentWeather("苏州")).thenReturn(currentWeather());
        when(client.fetchForecastWeather("苏州")).thenReturn(forecastWeather());
        MutableTicker ticker = new MutableTicker();
        WeatherCacheProperties properties = properties();
        properties.setNegativeTtl(Duration.ofSeconds(2));
        WeatherService service = new WeatherService(client, properties, ticker);

        assertThat(service.getWeather("192.0.2.9").get("city")).isEqualTo("获取定位失败");
        ticker.advance(Duration.ofMillis(1999));
        assertThat(service.getWeather("192.0.2.9").get("city")).isEqualTo("获取定位失败");
        verify(client, times(1)).resolveLocation("192.0.2.9");

        ticker.advance(Duration.ofMillis(2));
        assertThat(service.getWeather("192.0.2.9").get("city")).isEqualTo("苏州");
        verify(client, times(2)).resolveLocation("192.0.2.9");
        verify(client, times(1)).fetchCurrentWeather("苏州");
        verify(client, times(1)).fetchForecastWeather("苏州");
    }

    @Test
    void weatherFailureReturnsCompleteFallbackAndUsesNegativeCache() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("192.0.2.10")).thenReturn(cityLocation("成都"));
        when(client.fetchCurrentWeather("成都"))
                .thenThrow(new IllegalStateException("upstream unavailable"))
                .thenReturn(currentWeather());
        when(client.fetchForecastWeather("成都")).thenReturn(forecastWeather());
        MutableTicker ticker = new MutableTicker();
        WeatherCacheProperties properties = properties();
        properties.setNegativeTtl(Duration.ofSeconds(3));
        WeatherService service = new WeatherService(client, properties, ticker);

        AtomicReference<Map<String, String>> fallback = new AtomicReference<>();
        assertThatCode(() -> fallback.set(service.getWeather("192.0.2.10")))
                .doesNotThrowAnyException();
        assertThat(fallback.get())
                .containsEntry("city", "成都")
                .containsEntry("weather", "*")
                .containsEntry("weatherCode", "99")
                .containsEntry("tomorrowWeather", "多云")
                .containsKeys("temperature", "reportTime", "todayHighTemperature",
                        "todayLowTemperature", "tomorrowWeather", "tomorrowTemperature",
                        "tomorrowLowTemperature", "tomorrowHumidity", "tomorrowPrecipitation",
                        "tomorrowWindDirection", "tomorrowWindScale");

        ticker.advance(Duration.ofMillis(2999));
        assertThat(service.getWeather("192.0.2.10").get("weather")).isEqualTo("*");
        verify(client, times(1)).fetchCurrentWeather("成都");
        verify(client, times(1)).fetchForecastWeather("成都");

        ticker.advance(Duration.ofMillis(2));
        assertThat(service.getWeather("192.0.2.10").get("weather")).isEqualTo("晴");
        verify(client, times(2)).fetchCurrentWeather("成都");
        verify(client, times(1)).fetchForecastWeather("成都");
        verify(client, times(1)).resolveLocation("192.0.2.10");
    }

    @Test
    void forecastFailureDoesNotHideCurrentWeatherAndRetriesAfterNegativeTtl() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("192.0.2.11")).thenReturn(cityLocation("深圳"));
        when(client.fetchCurrentWeather("深圳")).thenReturn(currentWeather());
        when(client.fetchForecastWeather("深圳"))
                .thenThrow(new IllegalStateException("upstream unavailable"))
                .thenReturn(forecastWeather());
        MutableTicker ticker = new MutableTicker();
        WeatherCacheProperties properties = properties();
        properties.setNegativeTtl(Duration.ofSeconds(2));
        WeatherService service = new WeatherService(client, properties, ticker);

        assertThat(service.getWeather("192.0.2.11"))
                .containsEntry("city", "深圳")
                .containsEntry("weather", "晴")
                .containsEntry("tomorrowWeather", "*");
        ticker.advance(Duration.ofMillis(1999));
        assertThat(service.getWeather("192.0.2.11"))
                .containsEntry("weather", "晴")
                .containsEntry("tomorrowWeather", "*");
        verify(client, times(1)).fetchCurrentWeather("深圳");
        verify(client, times(1)).fetchForecastWeather("深圳");

        ticker.advance(Duration.ofMillis(2));
        assertThat(service.getWeather("192.0.2.11"))
                .containsEntry("weather", "晴")
                .containsEntry("tomorrowWeather", "多云");
        verify(client, times(1)).fetchCurrentWeather("深圳");
        verify(client, times(2)).fetchForecastWeather("深圳");
    }

    @Test
    void coordinatesArePreferredWithoutReplacingTheDisplayCity() {
        WeatherClient client = mock(WeatherClient.class);
        WeatherLocation location = location("衡阳市", "26.896", "112.572");
        when(client.resolveLocation("203.0.113.9")).thenReturn(location);
        when(client.fetchCurrentWeather("26.896:112.572")).thenReturn(currentWeather());
        when(client.fetchForecastWeather("26.896:112.572")).thenReturn(forecastWeather());
        WeatherService service = new WeatherService(client, properties(), new MutableTicker());

        Map<String, String> weather = service.getWeather("203.0.113.9");

        assertThat(weather)
                .containsEntry("city", "衡阳")
                .containsEntry("weather", "晴")
                .doesNotContainValue("26.896:112.572");
        verify(client, times(1)).fetchCurrentWeather("26.896:112.572");
        verify(client, times(1)).fetchForecastWeather("26.896:112.572");
        verify(client, times(0)).fetchCurrentWeather("衡阳");
        verify(client, times(0)).fetchForecastWeather("衡阳");
    }

    @Test
    void rejectedCoordinatesFallBackToNormalizedCityWithoutARequestStorm() {
        WeatherClient client = mock(WeatherClient.class);
        WeatherLocation location = location("衡阳市", "26.896", "112.572");
        when(client.resolveLocation("203.0.113.10")).thenReturn(location);
        when(client.fetchCurrentWeather("26.896:112.572"))
                .thenThrow(new IllegalStateException("forbidden"));
        when(client.fetchForecastWeather("26.896:112.572"))
                .thenThrow(new IllegalStateException("not found"));
        when(client.fetchCurrentWeather("衡阳")).thenReturn(currentWeather());
        when(client.fetchForecastWeather("衡阳")).thenReturn(forecastWeather());
        WeatherService service = new WeatherService(client, properties(), new MutableTicker());

        assertThat(service.getWeather("203.0.113.10"))
                .containsEntry("city", "衡阳")
                .containsEntry("weather", "晴")
                .containsEntry("tomorrowWeather", "多云");
        assertThat(service.getWeather("203.0.113.10")).containsEntry("weather", "晴");

        verify(client, times(1)).fetchCurrentWeather("26.896:112.572");
        verify(client, times(1)).fetchForecastWeather("26.896:112.572");
        verify(client, times(1)).fetchCurrentWeather("衡阳");
        verify(client, times(1)).fetchForecastWeather("衡阳");
    }

    @Test
    void locationOutsideTheProviderPlanIsSkippedForTheLocationTtl() {
        WeatherClient client = mock(WeatherClient.class);
        WeatherLocation london = location("伦敦", "51.5", "-0.12");
        when(client.resolveLocation("198.51.100.4")).thenReturn(london);
        HttpClientErrorException forbidden = HttpClientErrorException.create(
                HttpStatus.FORBIDDEN, "Forbidden", null,
                "{\"status_code\":\"AP010006\"}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        HttpClientErrorException notFound = HttpClientErrorException.create(
                HttpStatus.NOT_FOUND, "Not Found", null, null, null);
        when(client.fetchCurrentWeather(anyString())).thenThrow(forbidden);
        when(client.fetchForecastWeather("51.5:-0.12")).thenThrow(forbidden);
        when(client.fetchForecastWeather("伦敦")).thenThrow(notFound);
        MutableTicker ticker = new MutableTicker();
        WeatherService service = new WeatherService(client, properties(), ticker);

        assertThat(service.getWeather("198.51.100.4"))
                .containsEntry("city", "伦敦")
                .containsEntry("weather", "*");
        // 远超 1 秒的负缓存，但仍在 1 小时的定位缓存内：不再重复请求。
        ticker.advance(Duration.ofMinutes(30));
        service.getWeather("198.51.100.4");
        verify(client, times(1)).fetchCurrentWeather("51.5:-0.12");
        verify(client, times(1)).fetchCurrentWeather("伦敦");
        verify(client, times(1)).fetchForecastWeather("伦敦");
    }

    @Test
    void transientServerErrorStillUsesTheShortNegativeCache() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("198.51.100.5")).thenReturn(cityLocation("长沙"));
        when(client.fetchCurrentWeather("长沙"))
                .thenThrow(new IllegalStateException("timeout"))
                .thenReturn(currentWeather());
        when(client.fetchForecastWeather("长沙")).thenReturn(forecastWeather());
        MutableTicker ticker = new MutableTicker();
        WeatherService service = new WeatherService(client, properties(), ticker);

        assertThat(service.getWeather("198.51.100.5")).containsEntry("weather", "*");
        ticker.advance(Duration.ofSeconds(2));
        assertThat(service.getWeather("198.51.100.5")).containsEntry("weather", "晴");
        verify(client, times(2)).fetchCurrentWeather("长沙");
    }

    @Test
    void coordinateResolvedToTheDistrictShowsTheDistrict() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("203.0.113.21")).thenReturn(district("衡阳市", "雁峰区", "26.89", "112.6"));
        when(client.fetchCurrentWeather("26.89:112.6")).thenReturn(place(currentWeather(), "雁峰", "雁峰,衡阳,湖南,中国"));
        when(client.fetchForecastWeather("26.89:112.6")).thenReturn(place(forecastWeather(), "雁峰", "雁峰,衡阳,湖南,中国"));
        WeatherService service = new WeatherService(client, properties(), new MutableTicker());

        Map<String, String> weather = service.getWeather("203.0.113.21");

        assertThat(weather).containsEntry("city", "衡阳·雁峰区").containsEntry("weather", "晴")
                .doesNotContainKeys(WeatherClient.RESOLVED_NAME, WeatherClient.RESOLVED_PATH, "_placeLevel");
        verify(client, times(0)).fetchCurrentWeather("雁峰区");
        verify(client, times(0)).fetchCurrentWeather("衡阳");
    }

    @Test
    void cityLevelCoordinateTriesTheDistrictNameOnceAndChecksItBelongsToTheCity() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("203.0.113.22")).thenReturn(district("衡阳市", "衡山县", "27.2", "112.6"));
        when(client.fetchCurrentWeather("27.2:112.6")).thenReturn(place(currentWeather(), "衡阳", "衡阳,衡阳,湖南,中国"));
        when(client.fetchForecastWeather("27.2:112.6")).thenReturn(place(forecastWeather(), "衡阳", "衡阳,衡阳,湖南,中国"));
        Map<String, String> county = currentWeather();
        county.put("weather", "小雨");
        when(client.fetchCurrentWeather("衡山县")).thenReturn(place(county, "衡山", "衡山,衡阳,湖南,中国"));
        when(client.fetchForecastWeather("衡山县")).thenReturn(place(forecastWeather(), "衡山", "衡山,衡阳,湖南,中国"));
        WeatherService service = new WeatherService(client, properties(), new MutableTicker());

        assertThat(service.getWeather("203.0.113.22"))
                .containsEntry("city", "衡阳·衡山县").containsEntry("weather", "小雨");
        verify(client, times(0)).fetchCurrentWeather("衡阳");
    }

    @Test
    void districtNameThatResolvesToAnotherCityIsIgnored() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("203.0.113.23")).thenReturn(district("福州市", "鼓楼区", "26.08", "119.3"));
        when(client.fetchCurrentWeather("26.08:119.3")).thenReturn(place(currentWeather(), "福州", "福州,福州,福建,中国"));
        when(client.fetchForecastWeather("26.08:119.3")).thenReturn(place(forecastWeather(), "福州", "福州,福州,福建,中国"));
        Map<String, String> nanjing = currentWeather();
        nanjing.put("weather", "大雨");
        when(client.fetchCurrentWeather("鼓楼区")).thenReturn(place(nanjing, "鼓楼", "鼓楼,南京,江苏,中国"));
        when(client.fetchForecastWeather("鼓楼区")).thenReturn(place(forecastWeather(), "鼓楼", "鼓楼,南京,江苏,中国"));
        WeatherService service = new WeatherService(client, properties(), new MutableTicker());

        assertThat(service.getWeather("203.0.113.23"))
                .containsEntry("city", "福州·鼓楼区").containsEntry("weather", "晴")
                .containsEntry("sourceNote", "天气参考福州（市级）");
        verify(client, times(0)).fetchCurrentWeather("福州");
    }

    @Test
    void hengyangCountyLocationSurvivesAProviderPermissionFallback() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("203.0.113.41")).thenReturn(district("衡阳市", "衡阳县", "26.9", "112.6"));
        when(client.fetchCurrentWeather("26.9:112.6")).thenReturn(place(currentWeather(), "衡阳", "衡阳,衡阳,湖南,中国"));
        when(client.fetchForecastWeather("26.9:112.6")).thenReturn(place(forecastWeather(), "衡阳", "衡阳,衡阳,湖南,中国"));
        HttpClientErrorException denied = HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden", null,
                "{\"status_code\":\"AP010006\"}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        when(client.fetchCurrentWeather("衡阳县")).thenThrow(denied);
        when(client.fetchForecastWeather("衡阳县")).thenThrow(denied);
        Map<String, String> result = new WeatherService(client, properties(), new MutableTicker()).getWeather("203.0.113.41");
        assertThat(result).containsEntry("city", "衡阳·衡阳县").containsEntry("sourceNote", "天气参考衡阳（市级）")
                .containsEntry("weather", "晴").doesNotContainKeys("_placeLevel", WeatherClient.RESOLVED_NAME, WeatherClient.RESOLVED_PATH);
    }

    @Test
    void sourceNoteIdentifiesOnlyTheSegmentUsingBroaderWeather() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("203.0.113.42")).thenReturn(district("衡阳市", "雁峰区", null, null));
        when(client.fetchCurrentWeather("雁峰区")).thenReturn(place(currentWeather(), "雁峰", "雁峰,衡阳,湖南,中国"));
        when(client.fetchForecastWeather("雁峰区")).thenReturn(null);
        when(client.fetchForecastWeather("衡阳")).thenReturn(place(forecastWeather(), "衡阳", "衡阳,衡阳,湖南,中国"));
        Map<String, String> result = new WeatherService(client, properties(), new MutableTicker()).getWeather("203.0.113.42");
        assertThat(result).containsEntry("city", "衡阳·雁峰区").containsEntry("sourceNote", "预报参考衡阳（市级）");
    }

    @Test
    void unavailableWeatherStillShowsTheKnownCountyWithoutClaimingAWeatherSource() {
        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("203.0.113.43")).thenReturn(district("衡阳市", "衡阳县", null, null));
        Map<String, String> result = new WeatherService(client, properties(), new MutableTicker()).getWeather("203.0.113.43");
        assertThat(result).containsEntry("city", "衡阳·衡阳县").containsEntry("weather", "*").containsEntry("sourceNote", "");
    }

    @Test
    void rateLimitedForbiddenIsRetriedSoonInsteadOfCachedAsUnsupported() {
        HttpClientErrorException noPermission = HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden", null,
                "{\"status\":\"You do not have access to data of this city.\",\"status_code\":\"AP010006\"}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        HttpClientErrorException tooFast = HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden", null,
                "{\"status\":\"The API rate limit is exceeded.\",\"status_code\":\"AP010014\"}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        assertThat(WeatherService.isUnsupportedLocation(noPermission)).isTrue();
        assertThat(WeatherService.isUnsupportedLocation(tooFast)).isFalse();
        assertThat(WeatherService.isUnsupportedLocation(HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found", null,
                new byte[0], StandardCharsets.UTF_8))).isTrue();

        WeatherClient client = mock(WeatherClient.class);
        when(client.resolveLocation("203.0.113.30")).thenReturn(cityLocation("广州"));
        when(client.fetchCurrentWeather("广州")).thenThrow(tooFast).thenReturn(currentWeather());
        when(client.fetchForecastWeather("广州")).thenThrow(tooFast).thenReturn(forecastWeather());
        MutableTicker ticker = new MutableTicker();
        WeatherService service = new WeatherService(client, properties(), ticker);

        assertThat(service.getWeather("203.0.113.30")).containsEntry("weather", "*");
        ticker.advance(Duration.ofSeconds(2));
        assertThat(service.getWeather("203.0.113.30")).containsEntry("weather", "晴").containsEntry("city", "广州");
    }

    private static Map<String, String> place(Map<String, String> weather, String name, String path) {
        weather.put(WeatherClient.RESOLVED_NAME, name);
        weather.put(WeatherClient.RESOLVED_PATH, path);
        return weather;
    }

    private static WeatherLocation district(String city, String district, String latitude, String longitude) {
        IpLocationResult result = new IpLocationResult();
        result.setCode(200);
        result.setShi(city);
        result.setQu(district);
        result.setLat(latitude);
        result.setLon(longitude);
        return WeatherLocation.from(result);
    }

    private static WeatherCacheProperties properties() {
        WeatherCacheProperties properties = new WeatherCacheProperties();
        properties.setLocationMaxEntries(64);
        properties.setWeatherMaxEntries(16);
        properties.setLocationTtl(Duration.ofHours(1));
        properties.setWeatherTtl(Duration.ofMinutes(10));
        properties.setNegativeTtl(Duration.ofSeconds(1));
        return properties;
    }

    private static Map<String, String> currentWeather() {
        Map<String, String> weather = new HashMap<>();
        weather.put("weather", "晴");
        weather.put("weatherCode", "0");
        weather.put("temperature", "30");
        weather.put("reportTime", "2026-08-30 12:00:00");
        return weather;
    }

    private static Map<String, String> forecastWeather() {
        Map<String, String> weather = new HashMap<>();
        weather.put("todayHighTemperature", "34");
        weather.put("todayLowTemperature", "25");
        weather.put("tomorrowWeather", "多云");
        weather.put("tomorrowTemperature", "33");
        weather.put("tomorrowLowTemperature", "24");
        return weather;
    }

    private static WeatherLocation cityLocation(String city) {
        return location(city, null, null);
    }

    private static WeatherLocation location(String city, String latitude, String longitude) {
        IpLocationResult result = new IpLocationResult();
        result.setCode(200);
        result.setShi(city);
        result.setLat(latitude);
        result.setLon(longitude);
        return WeatherLocation.from(result);
    }

    private static final class MutableTicker implements Ticker {
        private final AtomicLong nanos = new AtomicLong();

        @Override
        public long read() {
            return nanos.get();
        }

        void advance(Duration duration) {
            nanos.addAndGet(duration.toNanos());
        }
    }
}
