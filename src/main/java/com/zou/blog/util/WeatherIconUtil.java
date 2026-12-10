package com.zou.blog.util;

/**
 * Normalizes Seniverse weather phenomenon codes for the official local icon set.
 */
public final class WeatherIconUtil {
    private WeatherIconUtil() {
    }

    public static String resolve(String weatherCode) {
        if (weatherCode == null || weatherCode.trim().isEmpty()) {
            return "99";
        }

        try {
            int code = Integer.parseInt(weatherCode.trim());
            if ((code >= 0 && code <= 38) || code == 99) {
                return Integer.toString(code);
            }
        } catch (NumberFormatException ignored) {
            // Invalid upstream values use Seniverse's official unknown icon.
        }
        return "99";
    }
}
