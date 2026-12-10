package com.zou.blog.security;

import com.zou.blog.model.dto.MaydayConst;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.*;
import java.io.IOException;

@Configuration
public class AdminProtectionConfig {
    @Bean
    FilterRegistrationBean<OncePerRequestFilter> adminIpFilter(AdminIpProtection guard) {
        OncePerRequestFilter filter=new OncePerRequestFilter() {
            @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
                    throws IOException,ServletException {
                res.setHeader("Cache-Control", "no-store");
                res.setHeader("Content-Security-Policy", "frame-ancestors 'self'; base-uri 'self'; form-action 'self'; object-src 'none'");
                res.setHeader("X-Content-Type-Options", "nosniff");
                res.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
                String ip=AdminIpProtection.client(req);
                long blocked;
                try {
                    boolean login="POST".equals(req.getMethod()) && req.getServletPath().matches("/admin/getLogin/?");
                    HttpSession session=req.getSession(false);
                    blocked=guard.check(ip, session!=null && session.getAttribute(MaydayConst.USER_SESSION_KEY)!=null, login);
                } catch (RuntimeException unavailable) {
                    logger.error("后台访问防护暂时不可用",unavailable);
                    res.sendError(503);return;
                }
                if (blocked>0) {
                    res.setStatus(429);res.setHeader("Retry-After",Long.toString(blocked));res.setHeader("Cache-Control","no-store");
                    res.setContentType("application/json;charset=UTF-8");
                    res.getWriter().write("{\"flag\":false,\"msg\":\"此 IP 的后台访问暂时受限，请稍后再试。\"}");return;
                }
                chain.doFilter(req,res);
            }
        };
        FilterRegistrationBean<OncePerRequestFilter> bean=new FilterRegistrationBean<>(filter);
        bean.addUrlPatterns("/admin","/admin/*");bean.setOrder(Ordered.HIGHEST_PRECEDENCE+20);return bean;
    }
}
