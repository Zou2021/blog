package com.zou.blog.email;

import com.zou.blog.mapper.custom.EmailNotificationMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;

/**
 * 兼容当前未启用 Flyway 的博客部署方式，启动时幂等创建通知表。
 */
@Slf4j
@Component
public class EmailNotificationSchemaInitializer {

    @Resource
    private EmailNotificationMapper emailNotificationMapper;

    @PostConstruct
    public void initialize() {
        emailNotificationMapper.createTableIfAbsent();
        log.info("邮件通知记录表检查完成");
    }
}
