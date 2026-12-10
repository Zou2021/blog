package com.zou.blog.config;

import com.zou.blog.web.interceptor.CsrfInterceptor;
import com.zou.blog.web.interceptor.IndexInterceptor;
import com.zou.blog.web.interceptor.InstallInterceptor;
import com.zou.blog.web.interceptor.LoginInterceptor;
import com.zou.blog.web.resource.UploadPathGuardResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistration;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.VersionResourceResolver;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.servlet.MultipartConfigElement;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {
    @Autowired
    private LoginInterceptor loginAuthenticator;
    @Autowired
    private IndexInterceptor indexInterceptor;
    @Autowired
    private InstallInterceptor installInterceptor;
    @Autowired
    private CsrfInterceptor csrfInterceptor;

    /**
     * 注册拦截器
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(loginAuthenticator).addPathPatterns("/admin/**")
                .excludePathPatterns("/admin/login", "/admin/login/", "/admin/getLogin", "/admin/getLogin/");
        // Expired sessions must reach the login flow before checking their obsolete CSRF token.
        registry.addInterceptor(csrfInterceptor).addPathPatterns("/admin/**", "/install", "/install/execute");
        // 不加路径限制会挂到 /** 上，静态资源的响应也会被塞 Set-Cookie：
        // 既让共享缓存/CDN 放弃缓存，又给每个 css/js/img 白白加一段响应头。
        // 客户端 ID 和 CSRF token 只有页面请求用得上。
        registry.addInterceptor(indexInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns("/js/**", "/css/**", "/img/**", "/fonts/**",
                        "/plugins/**", "/static/**", "/favicon.ico");
        registry.addInterceptor(installInterceptor).addPathPatterns("/**").excludePathPatterns("/install")
                .excludePathPatterns("/install/execute").excludePathPatterns("/js/**").excludePathPatterns("/css/**")
                .excludePathPatterns("/img/**").excludePathPatterns("/plugins/**");
    }

    /**
     * URL 前缀 -> classpath 位置。
     *
     * <p>注意 Spring 的语义：模式 {@code /plugins/**} 会先把 {@code /plugins/} 剥掉，
     * 再把剩下的部分拼到 location 后面。所以 location 必须是
     * {@code classpath:/static/plugins/}，写成 {@code classpath:/static/} 会 404。
     * 2026-09-11 第一次改就是栽在这里，线上 51/54 个静态资源全挂。
     *
     * <p>这张表同时被 addResourceHandlers 和 StaticResourceMappingContractTest 使用：
     * 测试会拿模板里所有 {@code @{/...}} 资源引用走一遍这张表，确认都能落到真实文件上。
     * 新增 static/ 下的目录时改这里，测试会替你兜住。</p>
     */
    public static final Map<String, String> STATIC_PREFIXES;

    static {
        Map<String, String> prefixes = new LinkedHashMap<>();
        prefixes.put("/css/", "static/css/");
        prefixes.put("/js/", "static/js/");
        prefixes.put("/img/", "static/img/");
        prefixes.put("/images/", "static/images/");
        prefixes.put("/fonts/", "static/fonts/");
        prefixes.put("/plugins/", "static/plugins/");
        prefixes.put("/static/", "static/");
        prefixes.put("/source/", "templates/themes/");
        STATIC_PREFIXES = Collections.unmodifiableMap(prefixes);
    }

    /** static/ 根层的零散文件，用带通配的模式挂，否则 extractPathWithinPattern 取不到文件名。 */
    private static final String[] STATIC_ROOT_FILE_PATTERNS = {
            "/*.html", "/*.ico", "/*.png", "/*.json", "/*.txt", "/*.xml"
    };

    /**
     * 释放静态资源。
     *
     * <p>不用 Spring Boot 默认的 {@code /**} 映射（已由
     * spring.web.resources.add-mappings: false 关掉），改成按真实前缀逐个挂载。
     *
     * <p>原因：Thymeleaf 每个 {@code @{...}} 都会走 response.encodeURL()，
     * ResourceUrlEncodingFilter 把它交给 ResourceUrlProvider 判断是不是静态资源。
     * 映射成 {@code /**} 时，{@code /post/xxx} 这类业务 URL 也成了候选，要进整条
     * 解析链走一遍；miss 的结果 CachingResourceResolver 并不缓存（只缓存命中），
     * 于是每次请求都重来。实测每链接 1~2 ms，归档页 387 个链接约 770 ms，
     * 取样线程栈有一半落在 DefaultResourceResolverChain.resolveUrlPath 上。
     *
     * <p>换成显式前缀后，非静态 URL 在模式匹配这一步就返回，不进链、不产生 IO。</p>
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        for (Map.Entry<String, String> entry : STATIC_PREFIXES.entrySet()) {
            String pattern = entry.getKey() + "**";
            String location = "classpath:/" + entry.getValue();
            ResourceHandlerRegistration registration =
                    registry.addResourceHandler(pattern).addResourceLocations(location);
            // 只有 /css 与 /js 带内容哈希：URL 形如 /css/airjournal-<md5>.css，可以长缓存
            if ("/css/".equals(entry.getKey()) || "/js/".equals(entry.getKey())) {
                registration.resourceChain(true).addResolver(
                        new VersionResourceResolver().addContentVersionStrategy("/**"));
            }
        }
        registry.addResourceHandler(STATIC_ROOT_FILE_PATTERNS)
                .addResourceLocations("classpath:/static/");
        // 通过addResourceHandler添加资源映射路径，然后通过addResourceLocations来指定路径。可以访问自定义upload文件夹
        registry.addResourceHandler("/upload/**").addResourceLocations("classpath:/upload/")
                .addResourceLocations("file:///" + System.getProperties().getProperty("user.home") + "/mayday/upload/")
                .resourceChain(false).addResolver(new UploadPathGuardResolver());
        WebMvcConfigurer.super.addResourceHandlers(registry);
    }

    /**
     * 文件上传配置
     *
     * @return
     */
    @Bean
    public MultipartConfigElement multipartConfigElement() {
        MultipartConfigFactory factory = new MultipartConfigFactory();
        // 单个文件最大 KB,MB
        factory.setMaxFileSize(DataSize.parse("10240KB"));
        /// 设置总上传数据总大小
        factory.setMaxRequestSize(DataSize.parse("102400KB"));
        return factory.createMultipartConfig();
    }
}
