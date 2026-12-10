package com.zou.blog.service.weather;

import com.zou.blog.model.dto.IpLocationResult;
import com.zou.blog.util.IpParseUtil;
import com.zou.blog.util.WeatherIconUtil;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class WeatherClient {

    static final String RESOLVED_NAME = "_resolvedName";
    static final String RESOLVED_PATH = "_resolvedPath";

    // Beaufort scale lower bounds for km/h, from Environment and Climate Change Canada.
    private static final int[] WIND_LEVEL_MINIMUMS = {1, 6, 12, 20, 29, 39, 50, 62, 75, 89, 103, 118};
    private static final String[] WIND_DIRECTIONS = {"北", "东北", "东", "东南", "南", "西南", "西", "西北"};
    private static final List<String> METRICS_COLUMNS =
            Arrays.asList("time", "latitude", "longitude", "ugrd10m", "vgrd10m", "rh2m");

    private final RestTemplate restTemplate;
    private final RestTemplate currentWeatherMetricsRestTemplate;
    private final String apiKey;
    private final String currentWeatherUrl;
    private final String forecastWeatherUrl;
    private final String currentMetricsUrl;

    public WeatherClient(
            RestTemplate restTemplate,
            @Qualifier("currentWeatherMetricsRestTemplate") RestTemplate currentWeatherMetricsRestTemplate,
            @Value("${weather.api.key:}") String apiKey,
            @Value("${weather.api.current-url:https://api.seniverse.com/v3/weather/now.json}")
                    String currentWeatherUrl,
            @Value("${weather.api.forecast-url:https://api.seniverse.com/v3/weather/daily.json}")
                    String forecastWeatherUrl,
            @Value("${weather.api.current-metrics-url:https://pae-paha.pacioos.hawaii.edu/erddap/griddap/ncep_global.json}")
                    String currentMetricsUrl) {
        this.restTemplate = restTemplate;
        this.currentWeatherMetricsRestTemplate = currentWeatherMetricsRestTemplate;
        this.apiKey = apiKey;
        this.currentWeatherUrl = currentWeatherUrl;
        this.forecastWeatherUrl = forecastWeatherUrl;
        this.currentMetricsUrl = currentMetricsUrl;
    }

    WeatherLocation resolveLocation(String ip) {
        IpLocationResult location = IpParseUtil.parseByApi(ip);
        return WeatherLocation.from(location);
    }

    Map<String, String> fetchCurrentWeather(String providerLocation) {
        Map<?, ?> current = restTemplate.getForObject(
                buildUri(currentWeatherUrl, providerLocation), Map.class);
        Map<String, String> weather = new HashMap<>();
        return readCurrentWeather(current, weather) ? weather : null;
    }

    Map<String, String> fetchForecastWeather(String providerLocation) {
        Map<?, ?> forecast = restTemplate.getForObject(
                buildUri(forecastWeatherUrl, providerLocation), Map.class);
        Map<String, String> weather = new HashMap<>();
        return readForecastWeather(forecast, weather) ? weather : null;
    }

    Map<String, String> fetchCurrentMetrics(String gridPoint, Instant validAt) {
        String[] point = gridPoint.split(":", 2);
        String slice = "[(" + validAt + ")][(" + point[0] + ")][(" + point[1] + ")]";
        URI uri = UriComponentsBuilder.fromHttpUrl(currentMetricsUrl)
                .query("ugrd10m" + slice + ",vgrd10m" + slice + ",rh2m" + slice)
                .build().encode().toUri();
        Map<?, ?> response = currentWeatherMetricsRestTemplate.getForObject(uri, Map.class);
        Map<String, String> metrics = new HashMap<>();
        if (response == null || !(response.get("table") instanceof Map)) {
            return metrics;
        }
        Map<?, ?> table = (Map<?, ?>) response.get("table");
        Object rows = table.get("rows");
        if (!METRICS_COLUMNS.equals(table.get("columnNames")) || !(rows instanceof List)) {
            return metrics;
        }
        List<?> values = (List<?>) rows;
        if (values.size() != 1 || !(values.get(0) instanceof List)) {
            return metrics;
        }
        List<?> sample = (List<?>) values.get(0);
        if (sample.size() != METRICS_COLUMNS.size() || !validAt.toString().equals(sample.get(0))
                || numericValue(sample.get(1)) != Double.parseDouble(point[0])
                || numericValue(sample.get(2)) != Double.parseDouble(point[1])) {
            return metrics;
        }
        double humidity = numericValue(sample.get(5));
        if (humidity >= 0 && humidity <= 100) {
            metrics.put("currentHumidity", String.valueOf(Math.round(humidity)));
        }
        double eastward = numericValue(sample.get(3));
        double northward = numericValue(sample.get(4));
        double speed = Math.hypot(eastward, northward) * 3.6;
        // Reject missing-value sentinels as well as implausible surface winds.
        if (Double.isFinite(speed) && speed <= 500) {
            int level = windLevel(speed);
            metrics.put("currentWindScale", Integer.toString(level));
            if (level != 0) {
                // Meteorological direction is where the wind comes from.
                double direction = (Math.toDegrees(Math.atan2(-eastward, -northward)) + 360) % 360;
                int sector = (int) ((direction + 22.5) / 45) % WIND_DIRECTIONS.length;
                metrics.put("currentWindDirection", WIND_DIRECTIONS[sector]);
            }
        }
        return metrics;
    }

    private static double numericValue(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : Double.NaN;
    }

    private static int windLevel(double speed) {
        for (int level = 0; level < WIND_LEVEL_MINIMUMS.length; level++) {
            if (speed < WIND_LEVEL_MINIMUMS[level]) {
                return level;
            }
        }
        return WIND_LEVEL_MINIMUMS.length;
    }

    private URI buildUri(String baseUrl, String providerLocation) {
        return UriComponentsBuilder.fromHttpUrl(baseUrl)
                .queryParam("key", apiKey)
                .queryParam("location", providerLocation)
                .queryParam("language", "zh-Hans")
                .queryParam("unit", "c")
                .build()
                .encode()
                .toUri();
    }

    @SuppressWarnings("unchecked")
    private boolean readCurrentWeather(Map<?, ?> response, Map<String, String> weather) {
        Map<String, Object> result = firstResult(response);
        if (result == null) {
            return false;
        }

        Object nowValue = result.get("now");
        if (!(nowValue instanceof Map)) {
            return false;
        }
        Map<String, Object> now = (Map<String, Object>) nowValue;
        String text = value(now, "text");
        String code = value(now, "code");
        String temperature = value(now, "temperature");
        if ("*".equals(text) || "*".equals(code) || "*".equals(temperature)) {
            return false;
        }

        putResolvedPlace(result, weather);
        weather.put("weather", text);
        weather.put("weatherCode", WeatherIconUtil.resolve(code));
        weather.put("temperature", temperature);
        weather.put("currentWindDirection", value(now, "wind_direction"));
        weather.put("currentWindScale", value(now, "wind_scale"));
        weather.put("currentHumidity", value(now, "humidity"));
        String lastUpdate = value(result, "last_update");
        weather.put("reportTime", "*".equals(lastUpdate)
                ? "*" : lastUpdate.replace("T", " ").split("\\+")[0]);
        return true;
    }

    @SuppressWarnings("unchecked")
    private boolean readForecastWeather(Map<?, ?> response, Map<String, String> weather) {
        Map<String, Object> result = firstResult(response);
        if (result == null || !(result.get("daily") instanceof List)) {
            return false;
        }
        List<?> daily = (List<?>) result.get("daily");
        if (daily.size() < 2 || !(daily.get(0) instanceof Map) || !(daily.get(1) instanceof Map)) {
            return false;
        }

        putResolvedPlace(result, weather);
        Map<String, Object> today = (Map<String, Object>) daily.get(0);
        Map<String, Object> tomorrow = (Map<String, Object>) daily.get(1);
        weather.put("todayHighTemperature", value(today, "high"));
        weather.put("todayLowTemperature", value(today, "low"));
        weather.put("tomorrowWeather", value(tomorrow, "text_day"));
        weather.put("tomorrowTemperature", value(tomorrow, "high"));
        weather.put("tomorrowLowTemperature", value(tomorrow, "low"));
        weather.put("tomorrowHumidity", value(tomorrow, "humidity"));
        weather.put("tomorrowPrecipitation", precipitationPercent(tomorrow));
        weather.put("tomorrowWindDirection", value(tomorrow, "wind_direction"));
        weather.put("tomorrowWindScale", value(tomorrow, "wind_scale"));
        return true;
    }

    /**
     * 心知按坐标或名字解析到的地点（name 如「雁峰」，path 如「雁峰,衡阳,湖南,中国」），
     * WeatherService 用它判断天气是不是区县的、按区县名查到的是不是本市；不会出现在页面数据里。
     */
    @SuppressWarnings("unchecked")
    private void putResolvedPlace(Map<String, Object> result, Map<String, String> weather) {
        Object location = result.get("location");
        if (!(location instanceof Map)) {
            return;
        }
        Map<String, Object> place = (Map<String, Object>) location;
        String name = value(place, "name");
        String path = value(place, "path");
        if (!"*".equals(name)) {
            weather.put(RESOLVED_NAME, name);
        }
        if (!"*".equals(path)) {
            weather.put(RESOLVED_PATH, path);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> firstResult(Map<?, ?> response) {
        if (response == null || !(response.get("results") instanceof List)) {
            return null;
        }
        List<?> results = (List<?>) response.get("results");
        if (results.isEmpty() || !(results.get(0) instanceof Map)) {
            return null;
        }
        return (Map<String, Object>) results.get(0);
    }

    private String precipitationPercent(Map<String, Object> weather) {
        String precipitation = value(weather, "precip");
        if ("*".equals(precipitation)) {
            return "*";
        }
        try {
            double parsed = Double.parseDouble(precipitation);
            return String.valueOf(Math.round(parsed <= 1D ? parsed * 100D : parsed));
        } catch (NumberFormatException ignored) {
            return "*";
        }
    }

    private String value(Map<String, Object> source, String key) {
        Object value = source.get(key);
        String text = value == null ? "" : String.valueOf(value).trim();
        return text.isEmpty() ? "*" : text;
    }
}
