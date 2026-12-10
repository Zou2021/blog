package com.zou.blog.config;
import com.total.ai.OfficialAiClient;
import com.total.ai.OfficialAiProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
@Configuration
@EnableConfigurationProperties(OfficialAiProperties.class)
@org.springframework.context.annotation.PropertySource("classpath:official-ai-defaults.properties")
public class OfficialAiConfiguration {
 @Bean(destroyMethod="close") public OfficialAiClient officialAiClient(OfficialAiProperties settings){return new OfficialAiClient(settings);}
}
