package com.zou.blog;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.client.RestTemplate;

// 没有 @EnableScheduling 时，Spring 不会注册 ScheduledAnnotationBeanPostProcessor，
// AiCommentScheduledTask 里的 @Scheduled 方法一次都不会执行 —— 类是 @Component，
// bean 建得出来，所以启动不报错，很难发现。缺了它，AI 审核/回复失败的评论
// 以及卡在 PENDING 的评论就完全没有兜底重试。
@EnableScheduling
@SpringBootApplication
@MapperScan("com.zou.blog.mapper")
@EnableTransactionManagement
@EnableCaching
public class BlogApplication {

    public static void main(String[] args) {
        SpringApplication.run(BlogApplication.class, args);
    }

    @Bean
    @Primary
    public RestTemplate restTemplate(
            @Value("${http.client.connect-timeout-ms:2000}") int connectTimeout,
            @Value("${http.client.read-timeout-ms:5000}") int readTimeout) {
        return timedRestTemplate(connectTimeout, readTimeout, false);
    }

    @Bean("articleAiRestTemplate")
    public RestTemplate articleAiRestTemplate(
            @Value("${http.client.connect-timeout-ms:2000}") int connectTimeout,
            @Value("${ai.chat.timeout:30000}") int readTimeout) {
        return timedRestTemplate(connectTimeout, readTimeout, true);
    }

    private RestTemplate timedRestTemplate(int connectTimeout, int readTimeout, boolean generationClient) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory() {
            @Override protected void prepareConnection(java.net.HttpURLConnection connection, String method) throws java.io.IOException {
                super.prepareConnection(connection, method);
                if (generationClient && com.total.ai.AiGenerationScope.isActive()) connection.setReadTimeout(0);
            }
        };
        requestFactory.setConnectTimeout(Math.max(1, connectTimeout));
        requestFactory.setReadTimeout(Math.max(1, readTimeout));
        return new RestTemplate(requestFactory);
    }

}
