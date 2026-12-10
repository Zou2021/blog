package com.zou.blog.web.support;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import javax.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

/** Only registered, read-only admin view routes may be used as a login destination. */
@Component
public class AdminReturnTarget {
    public static final String DEFAULT = "/admin/index";
    private final ObjectProvider<RequestMappingHandlerMapping> mappings;
    private final AntPathMatcher matcher = new AntPathMatcher();

    public AdminReturnTarget(ObjectProvider<RequestMappingHandlerMapping> mappings) {
        this.mappings = mappings;
    }

    public String resolve(String candidate) {
        String safe = validate(candidate);
        return safe == null ? DEFAULT : safe;
    }

    public String validate(String candidate) {
        if (candidate == null || candidate.length() > 4096
                || candidate.matches("(?s).*[\\x00-\\x20\\x7f\\\\].*")
                || candidate.matches("(?is).*%(?:0[0-9a-f]|1[0-9a-f]|7f).*")) return null;
        try {
            URI uri = new URI(candidate);
            String path = uri.getRawPath();
            if (uri.isAbsolute() || uri.getRawAuthority() != null || path == null
                    || !(path.equals("/admin") || path.startsWith("/admin/"))
                    || path.contains("%") || path.contains(";") || path.contains("//")
                    || !path.equals(uri.normalize().getRawPath())
                    || path.matches("(?i)/admin/(?:login|getLogin|exitLogon)/?")) return null;
            for (Map.Entry<RequestMappingInfo, HandlerMethod> route : mappings.getObject().getHandlerMethods().entrySet()) {
                HandlerMethod handler = route.getValue();
                Class<?> returns = handler.getMethod().getReturnType();
                Set<RequestMethod> methods = route.getKey().getMethodsCondition().getMethods();
                if ((!methods.isEmpty() && !methods.contains(RequestMethod.GET))
                        || !(returns == String.class || returns == ModelAndView.class)
                        || AnnotatedElementUtils.hasAnnotation(handler.getMethod(), ResponseBody.class)
                        || AnnotatedElementUtils.hasAnnotation(handler.getBeanType(), ResponseBody.class)) continue;
                for (String pattern : route.getKey().getPatternValues()) {
                    if (!(pattern.equals("/admin") || pattern.startsWith("/admin/"))) continue;
                    if (matcher.match(pattern, path) || path.endsWith("/")
                            && matcher.match(pattern, path.substring(0, path.length() - 1))) return candidate;
                }
            }
        } catch (IllegalArgumentException | java.net.URISyntaxException ignored) {
            // An invalid target falls back to the workspace; never redirect to an external URL.
        }
        return null;
    }

    public String forRequest(HttpServletRequest request) {
        if ("GET".equalsIgnoreCase(request.getMethod())) {
            String query = request.getQueryString();
            String target = validate(request.getRequestURI() + (query == null ? "" : "?" + query));
            if (target != null) return target;
        }
        try {
            URI referrer = new URI(request.getHeader("Referer"));
            // TLS may terminate at Nginx. Only copy a matching host's local view path,
            // never its scheme, authority or port into the redirect.
            if (("http".equalsIgnoreCase(referrer.getScheme()) || "https".equalsIgnoreCase(referrer.getScheme()))
                    && request.getServerName().equalsIgnoreCase(referrer.getHost()) && referrer.getRawUserInfo() == null) {
                String query = referrer.getRawQuery();
                return resolve(referrer.getRawPath() + (query == null ? "" : "?" + query));
            }
        } catch (Exception ignored) { }
        return DEFAULT;
    }

    public String loginUrl(String target) {
        try {
            return "/admin/login?returnTo=" + URLEncoder.encode(resolve(target), StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static boolean wantsJson(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        return "XMLHttpRequest".equalsIgnoreCase(request.getHeader("X-Requested-With"))
                || "empty".equalsIgnoreCase(request.getHeader("Sec-Fetch-Dest"))
                || accept != null && accept.toLowerCase(java.util.Locale.ROOT).contains("application/json");
    }
}
