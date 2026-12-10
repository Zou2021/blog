package com.zou.blog.service.miniapp;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 博客后台《小程序管理》访问炊想小程序后端（recipe 模块）内部后台 API 的连接参数。
 *
 * <p>对应 blog.yml 的 {@code miniapp.admin}。令牌与 recipe 共用环境变量 {@code RECIPE_ADMIN_TOKEN}，
 * 不配时后台页面只显示「小程序服务未启动或内部令牌未配置」的提示，不会报错。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "miniapp.admin")
public class MiniappAdminProperties {

    /** 内部后台 API 根地址，只允许本机回环。 */
    private String baseUrl = "http://127.0.0.1:8094/recipe/internal/admin";

    /** 共享令牌，请求头 X-Recipe-Admin-Token。 */
    private String token = "";

    private int connectTimeoutMs = 3000;

    private int readTimeoutMs = 10000;

    /** 令牌是否已配置；没配就没必要发请求。 */
    public boolean isConfigured() {
        return token != null && !token.trim().isEmpty();
    }
}
