package com.zou.blog.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MybatisPlusConfig {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        // 添加分页插件（关键配置）
        PaginationInnerInterceptor pagination = new PaginationInnerInterceptor(DbType.MYSQL);
        // 多个公开 GET 接口把 size 直接透传进 new Page<>(page, size) 且没有夹取，
        // 而 maxLimit 默认无限，?size=1000000 会真的发出 LIMIT 0,1000000。
        // 在拦截器上兜一次，所有分页查询一起受保护，不必逐个 controller 改。
        // 500 远高于站内实际用量（前台 10/12，后台 10/18），正常请求不受影响；
        // 超出的会被夹到 500 而不是报错。
        pagination.setMaxLimit(500L);
        interceptor.addInnerInterceptor(pagination);
        return interceptor;
    }
}