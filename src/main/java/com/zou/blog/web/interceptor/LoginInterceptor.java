package com.zou.blog.web.interceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.web.support.AdminReturnTarget;
import javax.servlet.http.HttpSession;

@Component
public class LoginInterceptor implements HandlerInterceptor {
	private final AdminReturnTarget targets;
	public LoginInterceptor(AdminReturnTarget targets) { this.targets = targets; }
	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
			throws Exception {
		response.setHeader("Cache-Control", "no-store");
		HttpSession session = request.getSession(false);
		Object obj = session == null ? null : session.getAttribute(MaydayConst.USER_SESSION_KEY);
		// 如果user不为空则放行
		if (obj instanceof com.zou.blog.model.domain.User && ((com.zou.blog.model.domain.User)obj).getUserId() != null) {
            request.setAttribute("unifiedAdminId", ((com.zou.blog.model.domain.User)obj).getUserId());
			return true;
		}
		if (AdminReturnTarget.wantsJson(request)) {
			response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
			response.setHeader("X-Admin-Login-Required", "1");
			response.setContentType("application/json;charset=UTF-8");
			response.getWriter().write("{\"flag\":false,\"code\":\"AUTH_REQUIRED\",\"msg\":\"登录已失效，请重新登录\"}");
		} else {
			response.sendRedirect(targets.loginUrl(targets.forRequest(request)));
		}
		return false;
	}

	@Override
	public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
			ModelAndView modelAndView) throws Exception {
	}

	@Override
	public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex)
			throws Exception {
	}
}
