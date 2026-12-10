package com.total.ai;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.*;
import org.springframework.core.env.MapPropertySource;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class OfficialAiPropertiesBindingTest {
 @Configuration @EnableConfigurationProperties(OfficialAiProperties.class)
 @PropertySource("classpath:official-ai-defaults.properties") static class Config {}
 @Test void conventionalEnvironmentVariablesConfigureAllFieldsWithoutEmbeddingCredentials(){
  Map<String,Object> env=new HashMap<>();env.put("AI_OFFICIAL_ENABLED","true");env.put("AI_OFFICIAL_API_KEY","synthetic-binding-test");env.put("AI_OFFICIAL_PROXY_PORT","18082");env.put("AI_OFFICIAL_PROXY_TOKEN",String.join("",Collections.nCopies(32,"t")));env.put("AI_OFFICIAL_IMAGE_MODEL","gpt-image-2.6-sunburst");
  new ApplicationContextRunner().withUserConfiguration(Config.class).withInitializer(c->c.getEnvironment().getPropertySources().addFirst(new MapPropertySource("synthetic-environment",env))).run(c->{OfficialAiProperties p=c.getBean(OfficialAiProperties.class);assertTrue(p.isConfigured());assertEquals("synthetic-binding-test",p.getApiKey());assertEquals(18082,p.getProxyPort());assertEquals(32,p.getProxyToken().length());assertEquals("gpt-image-2.6-sunburst",p.getImageModel());});
 }
 @Test void absentKeyDisablesPaidCallsAndExplicitDisableWins(){new ApplicationContextRunner().withUserConfiguration(Config.class).run(c->assertFalse(c.getBean(OfficialAiProperties.class).isConfigured()));new ApplicationContextRunner().withUserConfiguration(Config.class).withPropertyValues("ai.official.api-key=synthetic-test","ai.official.enabled=false").run(c->assertFalse(c.getBean(OfficialAiProperties.class).isConfigured()));}
 @Test void relayDefaultsNeedNoLocalTunnel(){new ApplicationContextRunner().withUserConfiguration(Config.class).run(c->{OfficialAiProperties p=c.getBean(OfficialAiProperties.class);assertEquals("https://api.openai.com/v1",p.getBaseUrl());assertEquals(0,p.getProxyPort());assertEquals("",p.getProxyToken());});}
}
