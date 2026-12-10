package com.zou.blog.service.weather;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.Ticker;
import com.zou.blog.config.WeatherCacheProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
public class WeatherService {

    /** 天气数据的覆盖级别，仅供内部生成来源说明；访客位置独立保留到县区。 */
    private static final String PLACE_LEVEL = "_placeLevel";
    private static final String PLACE_DISTRICT = "district";
    private static final String PLACE_CITY = "city";
    private static final Duration METRICS_INTERVAL = Duration.ofHours(3);

    private final WeatherClient client;
    private final Cache<String, LookupResult<WeatherLocation>> locationCache;
    private final Cache<WeatherLocation, LookupResult<Map<String, String>>> currentWeatherCache;
    private final Cache<WeatherLocation, LookupResult<Map<String, String>>> forecastWeatherCache;
    private final Cache<String, LookupResult<Map<String, String>>> currentMetricsCache;
    private final Duration negativeTtl;

    @Autowired
    public WeatherService(WeatherClient client, WeatherCacheProperties properties) {
        this(client, properties, Ticker.systemTicker());
    }

    WeatherService(WeatherClient client, WeatherCacheProperties properties, Ticker ticker) {
        this.client = client;
        this.negativeTtl = positiveDuration(properties.getNegativeTtl(), Duration.ofSeconds(30));
        Duration locationTtl = positiveDuration(properties.getLocationTtl(), Duration.ofHours(6));
        Duration weatherTtl = positiveDuration(properties.getWeatherTtl(), Duration.ofMinutes(10));
        this.locationCache = Caffeine.newBuilder()
                .maximumSize(Math.max(1, properties.getLocationMaxEntries()))
                .ticker(ticker)
                .expireAfter(new LookupResultExpiry<String, WeatherLocation>(
                        locationTtl, negativeTtl, negativeTtl))
                .build();
        this.currentWeatherCache = Caffeine.newBuilder()
                .maximumSize(Math.max(1, properties.getWeatherMaxEntries()))
                .ticker(ticker)
                .expireAfter(new LookupResultExpiry<WeatherLocation, Map<String, String>>(
                        weatherTtl, negativeTtl, locationTtl))
                .build();
        this.forecastWeatherCache = Caffeine.newBuilder()
                .maximumSize(Math.max(1, properties.getWeatherMaxEntries()))
                .ticker(ticker)
                .expireAfter(new LookupResultExpiry<WeatherLocation, Map<String, String>>(
                        weatherTtl, negativeTtl, locationTtl))
                .build();
        this.currentMetricsCache = Caffeine.newBuilder()
                .maximumSize(Math.max(1, properties.getWeatherMaxEntries()))
                .ticker(ticker)
                .expireAfter(new LookupResultExpiry<String, Map<String, String>>(
                        METRICS_INTERVAL, negativeTtl, negativeTtl))
                .build();
    }

    /**
     * 页面首屏用的占位天气：不查定位、不调天气接口，页面加载后由 blog-weather.js 取 /weather/fragment 换成真实值。
     * 值的形状与 {@link #getWeather} 一致，模板不用区分。
     */
    public static Map<String, String> pending() {
        Map<String, String> weather = new HashMap<>();
        weather.put("city", "");
        weather.put("sourceNote", "");
        weather.put("weather", "获取中");
        weather.put("weatherCode", "99");
        weather.put("temperature", "--");
        weather.put("reportTime", "--");
        weather.put("currentWindDirection", "*");
        weather.put("currentWindScale", "*");
        weather.put("currentHumidity", "*");
        weather.put("todayHighTemperature", "*");
        weather.put("todayLowTemperature", "*");
        weather.put("tomorrowWeather", "--");
        weather.put("tomorrowTemperature", "--");
        weather.put("tomorrowLowTemperature", "--");
        weather.put("tomorrowHumidity", "*");
        weather.put("tomorrowPrecipitation", "*");
        weather.put("tomorrowWindDirection", "*");
        weather.put("tomorrowWindScale", "*");
        return weather;
    }

    public Map<String, String> getWeather(String rawIp) {
        return getWeather(rawIp, false);
    }

    public Map<String, String> getWeatherWithCurrentMetrics(String rawIp) {
        return getWeather(rawIp, true);
    }

    private Map<String, String> getWeather(String rawIp, boolean includeCurrentMetrics) {
        String ip = normalizeIp(rawIp);
        LookupResult<WeatherLocation> location = locationCache.get(ip, this::loadLocation);
        if (location == null || !location.isSuccess()) {
            return unavailableWeather("获取定位失败");
        }

        WeatherLocation resolvedLocation = location.getValue();
        Map<String, String> weather = unavailableWeather(resolvedLocation.getDisplayCity());
        boolean currentCityLevel = false;
        boolean forecastCityLevel = false;
        LookupResult<Map<String, String>> current = currentWeatherCache.get(
                resolvedLocation, this::loadCurrentWeather);
        if (current != null && current.isSuccess()) {
            weather.putAll(current.getValue());
            currentCityLevel = PLACE_CITY.equals(current.getValue().get(PLACE_LEVEL));
        }
        LookupResult<Map<String, String>> forecast = forecastWeatherCache.get(
                resolvedLocation, this::loadForecastWeather);
        if (forecast != null && forecast.isSuccess()) {
            weather.putAll(forecast.getValue());
            forecastCityLevel = PLACE_CITY.equals(forecast.getValue().get(PLACE_LEVEL));
        }
        if (includeCurrentMetrics && current != null && current.isSuccess()) {
            fillCurrentMetrics(resolvedLocation, weather);
        }
        weather.remove(PLACE_LEVEL);
        // Location describes the visitor. Weather coverage is reported separately,
        // so a city-level fallback never erases a correctly resolved county.
        weather.put("city", resolvedLocation.displayLabel(true));
        weather.put("sourceNote", sourceNote(resolvedLocation, currentCityLevel, forecastCityLevel));
        return weather;
    }

    private void fillCurrentMetrics(WeatherLocation location, Map<String, String> weather) {
        boolean missingWind = missing(weather.get("currentWindScale"));
        boolean missingHumidity = missing(weather.get("currentHumidity"));
        if (!missingWind && !missingHumidity) {
            return;
        }
        String grid = location.currentMetricsGrid();
        if (grid == null) {
            return;
        }
        long now = Instant.now().getEpochSecond();
        Instant slot = Instant.ofEpochSecond(now - Math.floorMod(now, METRICS_INTERVAL.getSeconds()));
        LookupResult<Map<String, String>> extra = currentMetricsCache.get(grid + ":" + slot.getEpochSecond(),
                key -> loadCurrentMetrics(grid, slot));
        if (!extra.isSuccess()) {
            return;
        }
        Map<String, String> metrics = extra.getValue();
        if (missingWind && metrics.containsKey("currentWindScale")) {
            weather.put("currentWindScale", metrics.get("currentWindScale"));
            weather.put("currentWindDirection", metrics.getOrDefault("currentWindDirection", "*"));
        }
        if (missingHumidity && metrics.containsKey("currentHumidity")) {
            weather.put("currentHumidity", metrics.get("currentHumidity"));
        }
    }

    private LookupResult<Map<String, String>> loadCurrentMetrics(String grid, Instant slot) {
        try {
            Map<String, String> metrics = client.fetchCurrentMetrics(grid, slot);
            return metrics.isEmpty() ? LookupResult.failure() : LookupResult.success(metrics);
        } catch (RuntimeException error) {
            log.warn("实时风力或湿度补充接口暂不可用: {}", error.getClass().getSimpleName());
            return LookupResult.failure();
        }
    }

    private static boolean missing(String value) {
        return value == null || value.isEmpty() || "*".equals(value);
    }

    private String sourceNote(WeatherLocation location, boolean currentCity, boolean forecastCity) {
        if (location.getDistrict() == null || (!currentCity && !forecastCity)) {
            return "";
        }
        String segment = currentCity && forecastCity ? "天气" : currentCity ? "实时天气" : "预报";
        return segment + "参考" + location.getDisplayCity() + "（市级）";
    }

    private LookupResult<WeatherLocation> loadLocation(String ip) {
        try {
            WeatherLocation location = client.resolveLocation(ip);
            if (location == null) {
                log.warn("IP定位暂不可用，进入{}秒负缓存", negativeTtl.getSeconds());
                return LookupResult.failure();
            }
            return LookupResult.success(location);
        } catch (RuntimeException error) {
            log.warn("IP定位调用失败，进入{}秒负缓存: {}",
                    negativeTtl.getSeconds(), conciseMessage(error));
            return LookupResult.failure();
        }
    }

    private LookupResult<Map<String, String>> loadCurrentWeather(WeatherLocation location) {
        return loadWeatherSegment(location, false);
    }

    private LookupResult<Map<String, String>> loadForecastWeather(WeatherLocation location) {
        return loadWeatherSegment(location, true);
    }

    /**
     * 按候选顺序（坐标 → 区县名 → 城市名）取天气。定位到了区县时，优先要「确实是这个区县」的结果：
     * 坐标解析到的地点名对上区县就用；对不上（只解析到城市）先记下，再按区县名查一次，
     * 查到的路径里有本市才算数（防重名区县）；仍对不上就用记下的城市级结果，不再查城市名。
     */
    private LookupResult<Map<String, String>> loadWeatherSegment(
            WeatherLocation location, boolean forecast) {
        String failureType = "invalid response";
        Map<String, String> cityLevel = null;
        // 心知天气的套餐只覆盖国内城市：海外位置固定返回 403（无权访问该城市）或 404（找不到位置）。
        // 这种失败重试也不会好，按定位缓存的时长记住它，不再每 30 秒打一次接口、刷一条 WARN。
        boolean unsupportedEverywhere = !location.getProviderLocations().isEmpty();
        for (String providerLocation : location.getProviderLocations()) {
            if (cityLevel != null && !location.isDistrictQuery(providerLocation)) {
                continue;
            }
            try {
                Map<String, String> weather = forecast
                        ? client.fetchForecastWeather(providerLocation)
                        : client.fetchCurrentWeather(providerLocation);
                if (weather != null && !weather.isEmpty()) {
                    String resolvedName = weather.get(WeatherClient.RESOLVED_NAME);
                    String resolvedPath = weather.get(WeatherClient.RESOLVED_PATH);
                    Map<String, String> clean = new HashMap<>(weather);
                    clean.remove(WeatherClient.RESOLVED_NAME);
                    clean.remove(WeatherClient.RESOLVED_PATH);
                    unsupportedEverywhere = false;
                    if (location.isDistrictQuery(providerLocation)
                            && !location.pathBelongsToCity(resolvedPath)) {
                        continue;
                    }
                    boolean districtLevel = location.matchesDistrict(resolvedName);
                    clean.put(PLACE_LEVEL, districtLevel ? PLACE_DISTRICT : PLACE_CITY);
                    if (districtLevel || location.getDistrict() == null) {
                        return LookupResult.success(Collections.unmodifiableMap(clean));
                    }
                    if (cityLevel == null) {
                        cityLevel = clean;
                    }
                    continue;
                }
            } catch (RuntimeException error) {
                // Do not log the exception message: RestTemplate exceptions can
                // include the request URI, whose location parameter may contain
                // the visitor's precise coordinates.
                failureType = error.getClass().getSimpleName();
                unsupportedEverywhere &= isUnsupportedLocation(error);
                continue;
            }
            unsupportedEverywhere = false;
        }
        if (cityLevel != null) {
            return LookupResult.success(Collections.unmodifiableMap(cityLevel));
        }
        if (unsupportedEverywhere) {
            log.info("{}天气不覆盖该位置，按定位缓存时长跳过: city={}",
                    forecast ? "预报" : "实时", location.getDisplayCity());
            return LookupResult.unsupported();
        }
        log.warn("{}天气暂不可用，进入{}秒负缓存: city={}, reason={}",
                forecast ? "预报" : "实时", negativeTtl.getSeconds(),
                location.getDisplayCity(), failureType);
        return LookupResult.failure();
    }

    /**
     * 只有「这个地点确实查不了」才按定位时长长缓存：404（AP010010 没有这个地点）或 403 且是 AP010006（没有权限访问这个地点）。
     * 心知的「访问频率超过限制」（AP010014）、余额不足等也是 403，以前一律当成不覆盖记 6 小时——
     * 10-08 一阵集中请求触发限频，广州、北京等城市的访客因此整段时间看不到天气。这些只按短的负缓存重试。
     */
    static boolean isUnsupportedLocation(RuntimeException error) {
        if (!(error instanceof HttpClientErrorException)) {
            return false;
        }
        HttpClientErrorException clientError = (HttpClientErrorException) error;
        HttpStatus status = clientError.getStatusCode();
        if (status == HttpStatus.NOT_FOUND) {
            return true;
        }
        if (status != HttpStatus.FORBIDDEN) {
            return false;
        }
        String body = clientError.getResponseBodyAsString();
        return body != null && body.contains("AP010006");
    }

    private String normalizeIp(String rawIp) {
        if (rawIp == null || rawIp.trim().isEmpty()) {
            return "unknown";
        }
        String ip = rawIp.trim();
        return "0:0:0:0:0:0:0:1".equals(ip) ? "223.160.219.130" : ip;
    }

    private Map<String, String> unavailableWeather(String city) {
        HashMap<String, String> weather = new HashMap<>();
        weather.put("city", city);
        weather.put("sourceNote", "");
        weather.put("weather", "*");
        weather.put("weatherCode", "99");
        weather.put("temperature", "*");
        weather.put("reportTime", LocalDateTime.now().toString().replace("T", " ").split("\\.")[0]);
        weather.put("currentWindDirection", "*");
        weather.put("currentWindScale", "*");
        weather.put("currentHumidity", "*");
        weather.put("todayHighTemperature", "*");
        weather.put("todayLowTemperature", "*");
        weather.put("tomorrowWeather", "*");
        weather.put("tomorrowTemperature", "*");
        weather.put("tomorrowLowTemperature", "*");
        weather.put("tomorrowHumidity", "*");
        weather.put("tomorrowPrecipitation", "*");
        weather.put("tomorrowWindDirection", "*");
        weather.put("tomorrowWindScale", "*");
        return weather;
    }

    private String conciseMessage(RuntimeException error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName() : message;
    }

    private Duration positiveDuration(Duration configured, Duration fallback) {
        return configured == null || configured.isZero() || configured.isNegative()
                ? fallback : configured;
    }

    private static final class LookupResult<T> {
        private final T value;
        private final boolean success;
        private final boolean unsupported;

        private LookupResult(T value, boolean success, boolean unsupported) {
            this.value = value;
            this.success = success;
            this.unsupported = unsupported;
        }

        static <T> LookupResult<T> success(T value) {
            return new LookupResult<>(value, true, false);
        }

        static <T> LookupResult<T> failure() {
            return new LookupResult<>(null, false, false);
        }

        /** 服务商明确不覆盖该位置：同样是失败，但要缓存得更久。 */
        static <T> LookupResult<T> unsupported() {
            return new LookupResult<>(null, false, true);
        }

        T getValue() {
            return value;
        }

        boolean isSuccess() {
            return success;
        }

        boolean isUnsupported() {
            return unsupported;
        }
    }

    private static final class LookupResultExpiry<K, T>
            implements Expiry<K, LookupResult<T>> {
        private final long successNanos;
        private final long failureNanos;
        private final long unsupportedNanos;

        private LookupResultExpiry(Duration successTtl, Duration failureTtl, Duration unsupportedTtl) {
            this.successNanos = toPositiveNanos(successTtl);
            this.failureNanos = toPositiveNanos(failureTtl);
            this.unsupportedNanos = toPositiveNanos(unsupportedTtl);
        }

        @Override
        public long expireAfterCreate(K key, LookupResult<T> value, long currentTime) {
            return ttl(value);
        }

        @Override
        public long expireAfterUpdate(
                K key, LookupResult<T> value, long currentTime, long currentDuration) {
            return ttl(value);
        }

        private long ttl(LookupResult<T> value) {
            if (value.isSuccess()) {
                return successNanos;
            }
            return value.isUnsupported() ? unsupportedNanos : failureNanos;
        }

        @Override
        public long expireAfterRead(
                K key, LookupResult<T> value, long currentTime, long currentDuration) {
            return currentDuration;
        }

        private static long toPositiveNanos(Duration duration) {
            long nanos;
            try {
                nanos = duration.toNanos();
            } catch (ArithmeticException overflow) {
                nanos = Long.MAX_VALUE;
            }
            return Math.max(1L, Math.min(nanos, TimeUnit.DAYS.toNanos(3650)));
        }
    }
}
