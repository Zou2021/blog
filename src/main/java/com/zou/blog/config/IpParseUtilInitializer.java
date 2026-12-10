package com.zou.blog.config;

import com.zou.blog.util.IpParseUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

import javax.annotation.Resource;

/**
 * IpParseUtil初始化器
 * 在Spring容器启动后初始化IpParseUtil的配置
 *
 * @author zxf
 * @version v1.0.0
 * @date 2026/4/1
 */
@Slf4j
@Configuration
public class IpParseUtilInitializer implements CommandLineRunner {

    @Resource
    private IpApiConfig ipApiConfig;

    @Autowired(required = false)
    private RestTemplate restTemplate;

    @Override
    public void run(String... args) {
        // 如果没有配置RestTemplate，创建一个默认的
        if (restTemplate == null) {
            restTemplate = new RestTemplate();
            log.info("创建默认RestTemplate用于IP定位API调用");
        }

        // 初始化IpParseUtil
        IpParseUtil.init(ipApiConfig, restTemplate);

        // 检查配置
        if (ipApiConfig.getId() == null || ipApiConfig.getKey() == null
                || ipApiConfig.getId().trim().isEmpty() || ipApiConfig.getKey().trim().isEmpty()) {
            log.warn("接口盒子IP定位API未配置(id或key为空)，定位失败时将保存为IP未知");
        } else {
            log.info("接口盒子IP定位API已配置，用户ID: {}", ipApiConfig.getId());
        }
    }
}
