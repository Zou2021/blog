package com.zou.blog.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Data
@Component
@ConfigurationProperties(prefix = "weather.cache")
public class WeatherCacheProperties {

    private int locationMaxEntries = 4096;
    private int weatherMaxEntries = 256;
    private Duration locationTtl = Duration.ofHours(6);
    private Duration weatherTtl = Duration.ofMinutes(10);
    private Duration negativeTtl = Duration.ofSeconds(30);
}
