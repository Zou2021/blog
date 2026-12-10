package com.zou.blog.service.weather;

import com.zou.blog.model.dto.IpLocationResult;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WeatherClientTest {

    @Test
    void fetchesOnlyTheCurrentGridAndConvertsWindAndHumidity() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        WeatherClient client = new WeatherClient(restTemplate, restTemplate, "test-key", "", "", "https://weather.test/grid.json");
        Instant slot = Instant.parse("2026-12-08T09:00:00Z");
        String slice = "%5B(2026-12-08T09:00:00Z)%5D%5B(27.0)%5D%5B(112.5)%5D";
        String uri = "https://weather.test/grid.json?ugrd10m" + slice + ",vgrd10m" + slice + ",rh2m" + slice;
        String header = "{\"table\":{\"columnNames\":[\"time\",\"latitude\",\"longitude\",\"ugrd10m\",\"vgrd10m\",\"rh2m\"],";
        server.expect(once(), requestTo(uri)).andRespond(withSuccess(header
                + "\"rows\":[[\"2026-12-08T09:00:00Z\",27,112.5,-0.41,-4.63,80.4]]}}", MediaType.APPLICATION_JSON));
        assertThat(client.fetchCurrentMetrics("27.0:112.5", slot))
                .containsEntry("currentWindDirection", "北")
                .containsEntry("currentWindScale", "3")
                .containsEntry("currentHumidity", "80");
        server.verify();
    }

    @Test
    void rejectsWeatherForADifferentTimeOrGrid() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        WeatherClient client = new WeatherClient(restTemplate, restTemplate, "", "", "", "https://weather.test/grid.json");
        Instant slot = Instant.parse("2026-12-08T09:00:00Z");
        String header = "{\"table\":{\"columnNames\":[\"time\",\"latitude\",\"longitude\",\"ugrd10m\",\"vgrd10m\",\"rh2m\"],";
        server.expect(request -> {}).andRespond(withSuccess(header
                + "\"rows\":[[\"2026-12-08T06:00:00Z\",27,112.5,0,0,50]]}}", MediaType.APPLICATION_JSON));
        server.expect(request -> {}).andRespond(withSuccess(header
                + "\"rows\":[[\"2026-12-08T09:00:00Z\",28,112.5,0,0,50]]}}", MediaType.APPLICATION_JSON));

        assertThat(client.fetchCurrentMetrics("27.0:112.5", slot)).isEmpty();
        assertThat(client.fetchCurrentMetrics("27.0:112.5", slot)).isEmpty();
        server.verify();
    }

    @Test
    void sendsChineseCityWithSinglePercentEncoding() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        WeatherClient client = new WeatherClient(
                restTemplate, restTemplate,
                "test-key",
                "https://weather.test/v3/weather/now.json",
                "https://weather.test/v3/weather/daily.json", "https://weather.test/grid.json");

        server.expect(once(), requestTo("https://weather.test/v3/weather/now.json"
                        + "?key=test-key&location=%E8%A1%A1%E9%98%B3&language=zh-Hans&unit=c"))
                .andExpect(method(GET))
                .andRespond(withSuccess(currentWeatherJson(), MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo("https://weather.test/v3/weather/daily.json"
                        + "?key=test-key&location=%E8%A1%A1%E9%98%B3&language=zh-Hans&unit=c"))
                .andExpect(method(GET))
                .andRespond(withSuccess(forecastWeatherJson(), MediaType.APPLICATION_JSON));

        Map<String, String> current = client.fetchCurrentWeather("衡阳");
        Map<String, String> forecast = client.fetchForecastWeather("衡阳");

        assertThat(current)
                .containsEntry("weather", "阴")
                .containsEntry("temperature", "30")
                .containsEntry("currentWindDirection", "东北")
                .containsEntry("currentWindScale", "2")
                .containsEntry("currentHumidity", "70");
        assertThat(forecast)
                .containsEntry("tomorrowWeather", "多云")
                .containsEntry("tomorrowHumidity", "70");
        server.verify();
    }

    @Test
    void sendsCoordinatesAsTheProviderLocationWithoutAddingThemToWeatherData() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        WeatherClient client = new WeatherClient(
                restTemplate, restTemplate,
                "test-key",
                "https://weather.test/v3/weather/now.json",
                "https://weather.test/v3/weather/daily.json", "https://weather.test/grid.json");

        server.expect(once(), requestTo("https://weather.test/v3/weather/now.json"
                        + "?key=test-key&location=26.896:112.572&language=zh-Hans&unit=c"))
                .andExpect(method(GET))
                .andRespond(withSuccess(currentWeatherJson(), MediaType.APPLICATION_JSON));

        Map<String, String> current = client.fetchCurrentWeather("26.896:112.572");

        assertThat(current)
                .containsEntry("weather", "阴")
                .doesNotContainKey("city")
                .doesNotContainValue("26.896:112.572");
        server.verify();
    }

    @Test
    void validCoordinatesArePreferredAndCityIsNormalizedForDisplayAndFallback() {
        IpLocationResult result = location("衡阳市", "26.896000", "112.572000");

        WeatherLocation location = WeatherLocation.from(result);

        assertThat(location.getDisplayCity()).isEqualTo("衡阳");
        assertThat(location.getProviderLocations())
                .containsExactly("26.896:112.572", "衡阳");
    }

    @Test
    void invalidCoordinatesFallBackToTheNormalizedCity() {
        IpLocationResult result = location("杭州市", "91", "120.15");

        WeatherLocation location = WeatherLocation.from(result);

        assertThat(location.getDisplayCity()).isEqualTo("杭州");
        assertThat(location.getProviderLocations()).containsExactly("杭州");
    }

    @Test
    void exponentCoordinatesAreRejectedBeforeDecimalExpansion() {
        IpLocationResult result = location("杭州市", "1E-999999999", "120.15");

        WeatherLocation location = WeatherLocation.from(result);

        assertThat(location.getDisplayCity()).isEqualTo("杭州");
        assertThat(location.getProviderLocations()).containsExactly("杭州");
    }

    @Test
    void districtIsKeptForLookupAndRejectedWhenItOnlyRepeatsTheCity() {
        IpLocationResult result = location("衡阳市", "26.89", "112.6");
        result.setQu("雁峰区");
        WeatherLocation location = WeatherLocation.from(result);
        assertThat(location.getDistrict()).isEqualTo("雁峰区");
        assertThat(location.getProviderLocations()).containsExactly("26.89:112.6", "雁峰区", "衡阳");
        assertThat(location.matchesDistrict("雁峰")).isTrue();
        assertThat(location.matchesDistrict("衡阳")).isFalse();
        assertThat(location.displayLabel(true)).isEqualTo("衡阳·雁峰区");
        assertThat(location.displayLabel(false)).isEqualTo("衡阳");
        assertThat(location.pathBelongsToCity("雁峰,衡阳,湖南,中国")).isTrue();
        assertThat(location.pathBelongsToCity("鼓楼,南京,江苏,中国")).isFalse();

        // 长沙县去掉「县」和城市同名：只认全称，城市级的「长沙」不能当成县
        IpLocationResult county = location("长沙市", null, null);
        county.setQu("长沙县");
        WeatherLocation changsha = WeatherLocation.from(county);
        assertThat(changsha.matchesDistrict("长沙")).isFalse();
        assertThat(changsha.matchesDistrict("长沙县")).isTrue();

        for (String noise : new String[]{"", "0", "未知", "衡阳市", "衡阳"}) {
            IpLocationResult same = location("衡阳市", null, null);
            same.setQu(noise);
            assertThat(WeatherLocation.from(same).getDistrict()).as(noise).isNull();
        }
    }

    @Test
    void resolvedPlaceIsReadFromTheProviderForTheServiceOnly() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        WeatherClient client = new WeatherClient(restTemplate, restTemplate, "test-key",
                "https://weather.test/v3/weather/now.json", "https://weather.test/v3/weather/daily.json",
                "https://weather.test/grid.json");
        server.expect(once(), requestTo("https://weather.test/v3/weather/now.json"
                        + "?key=test-key&location=26.89:112.6&language=zh-Hans&unit=c"))
                .andRespond(withSuccess("{\"results\":[{\"location\":{\"name\":\"雁峰\",\"path\":\"雁峰,衡阳,湖南,中国\"},"
                        + "\"now\":{\"text\":\"晴\",\"code\":\"0\",\"temperature\":\"21\"},"
                        + "\"last_update\":\"2026-10-08T10:00:00+08:00\"}]}", MediaType.APPLICATION_JSON));

        Map<String, String> current = client.fetchCurrentWeather("26.89:112.6");

        assertThat(current)
                .containsEntry(WeatherClient.RESOLVED_NAME, "雁峰")
                .containsEntry(WeatherClient.RESOLVED_PATH, "雁峰,衡阳,湖南,中国");
        server.verify();
    }

    private static IpLocationResult location(String city, String latitude, String longitude) {
        IpLocationResult result = new IpLocationResult();
        result.setCode(200);
        result.setShi(city);
        result.setLat(latitude);
        result.setLon(longitude);
        return result;
    }

    private static String currentWeatherJson() {
        return "{\"results\":[{\"location\":{\"name\":\"衡阳\"},"
                + "\"now\":{\"text\":\"阴\",\"code\":\"9\",\"temperature\":\"30\","
                + "\"wind_direction\":\"东北\",\"wind_scale\":\"2\",\"humidity\":\"70\"},"
                + "\"last_update\":\"2026-08-28T20:00:00+08:00\"}]}";
    }

    private static String forecastWeatherJson() {
        return "{\"results\":[{\"daily\":["
                + "{\"high\":\"34\",\"low\":\"25\"},"
                + "{\"text_day\":\"多云\",\"high\":\"33\",\"low\":\"24\","
                + "\"humidity\":\"70\",\"precip\":\"0.25\","
                + "\"wind_direction\":\"南\",\"wind_scale\":\"2\"}]}]}";
    }
}
