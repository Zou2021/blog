package com.zou.blog.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WeatherIconUtilTest {

    @Test
    void preservesEveryOfficialSeniverseWeatherCode() {
        for (int code = 0; code <= 38; code++) {
            assertEquals(Integer.toString(code), WeatherIconUtil.resolve(Integer.toString(code)));
        }
        assertEquals("99", WeatherIconUtil.resolve("99"));
        assertEquals("9", WeatherIconUtil.resolve(" 09 "));
    }

    @Test
    void fallsBackForMissingOrUnsupportedCodes() {
        assertEquals("99", WeatherIconUtil.resolve(null));
        assertEquals("99", WeatherIconUtil.resolve(""));
        assertEquals("99", WeatherIconUtil.resolve("404"));
        assertEquals("99", WeatherIconUtil.resolve("cloudy"));
    }
}
