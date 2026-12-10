package com.zou.blog.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 接口盒子IP定位API配置
 *
 * @author zxf
 * @version v1.0.0
 * @date 2026/4/1
 */
@Data
@Component
@ConfigurationProperties(prefix = "ipapi")
public class IpApiConfig {

    /**
     * 用户中心的数字ID
     */
    private String id;

    /**
     * 用户中心通讯秘钥
     */
    private String key;

    /**
     * API请求地址
     */
    private String url = "https://cn.apihz.cn/api/ip/chaapi.php";

    /**
     * 查询通道(0-2)，0为综合通道(默认)
     */
    private int channel = 0;
}
