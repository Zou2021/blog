package com.zou.blog.web.interceptor;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.util.UUID;

@Component
public class CsrfInterceptor implements HandlerInterceptor {
    public static final String TOKEN_SESSION_KEY = "csrfToken";
    public static final String TOKEN_PARAM = "_csrf";
    public static final String TOKEN_HEADER = "X-CSRF-TOKEN";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        response.setHeader("Cache-Control", "no-store");
        HttpSession session = request.getSession(true);
        ensureToken(request, session);

        if (isSafeMethod(request.getMethod())) {
            return true;
        }

        String sessionToken = (String) session.getAttribute(TOKEN_SESSION_KEY);
        String requestToken = request.getHeader(TOKEN_HEADER);
        if (requestToken == null || requestToken.length() == 0) {
            requestToken = request.getParameter(TOKEN_PARAM);
        }
        if (sessionToken != null && sessionToken.equals(requestToken)) {
            return true;
        }

        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        if (isAjax(request)) {
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"flag\":false,\"msg\":\"CSRF token invalid\"}");
        } else {
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write("CSRF token invalid");
        }
        return false;
    }

    private void ensureToken(HttpServletRequest request, HttpSession session) {
        String token = (String) session.getAttribute(TOKEN_SESSION_KEY);
        if (token == null || token.length() == 0) {
            token = UUID.randomUUID().toString();
            session.setAttribute(TOKEN_SESSION_KEY, token);
        }
        request.setAttribute(TOKEN_SESSION_KEY, token);
        request.setAttribute("csrfHeaderName", TOKEN_HEADER);
        request.setAttribute("csrfParamName", TOKEN_PARAM);
    }

    private boolean isSafeMethod(String method) {
        return "GET".equalsIgnoreCase(method)
                || "HEAD".equalsIgnoreCase(method)
                || "OPTIONS".equalsIgnoreCase(method)
                || "TRACE".equalsIgnoreCase(method);
    }

    private boolean isAjax(HttpServletRequest request) {
        String requestedWith = request.getHeader("X-Requested-With");
        String accept = request.getHeader("Accept");
        return "XMLHttpRequest".equalsIgnoreCase(requestedWith)
                || (accept != null && accept.toLowerCase().contains("application/json"));
    }
}
