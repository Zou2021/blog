package com.zou.blog.web.interceptor;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.util.Commons;
import com.zou.blog.util.SeoMeta;

import java.util.UUID;

/**
 * 前台拦截器
 */
@Component
public class IndexInterceptor implements HandlerInterceptor {
	@org.springframework.beans.factory.annotation.Autowired(required=false)
	private com.zou.blog.service.PublicAiGuard publicAiGuard;

	@Autowired
	private Commons commons;

	// 客户端ID Cookie名称
	private static final String CLIENT_ID_COOKIE = "blog_client_id";
	// Cookie有效期（天）
	private static final int COOKIE_MAX_AGE = 365;

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
			throws Exception {
		// 确保每个请求都有客户端ID
		ensureClientId(request, response);
		HttpSession session = request.getSession(false);
		if (session != null && session.getAttribute(MaydayConst.USER_SESSION_KEY) != null) {
			String token = (String) session.getAttribute(CsrfInterceptor.TOKEN_SESSION_KEY);
			if (!StringUtils.hasText(token)) {
				token = UUID.randomUUID().toString();
				session.setAttribute(CsrfInterceptor.TOKEN_SESSION_KEY, token);
			}
			request.setAttribute("commentCsrfToken", token);
		}
        if (publicAiGuard != null) {
            request.setAttribute("aiRequestToken",publicAiGuard.issue(String.valueOf(request.getAttribute("clientId"))));
            if ("GET".equalsIgnoreCase(request.getMethod()) && handler instanceof org.springframework.web.method.HandlerMethod) {
                response.setHeader("Cache-Control","private, no-store");
            }
        }
		return true;
	}

	/**
	 * 确保请求有客户端ID（用于文章解锁验证追踪）
	 */
	private void ensureClientId(HttpServletRequest request, HttpServletResponse response) {
		String clientId = null;

		// 1. 从Cookie获取
		Cookie[] cookies = request.getCookies();
		if (cookies != null) {
			for (Cookie cookie : cookies) {
				if (CLIENT_ID_COOKIE.equals(cookie.getName())) {
					clientId = cookie.getValue();
					break;
				}
			}
		}

		// 2. 从请求头获取
		if (!StringUtils.hasText(clientId)) {
			clientId = request.getHeader("X-Client-Id");
		}

		if (clientId != null && !clientId.matches("[A-Za-z0-9_-]{8,128}")) clientId = null;

		// 3. 生成新的客户端ID
		if (!StringUtils.hasText(clientId)) {
			clientId = generateClientId();
		}

		// 4. 设置到request属性中，供后续使用
		request.setAttribute("clientId", clientId);

		// 5. 设置Cookie（如果不存在或已过期）
		boolean needSetCookie = true;
		if (cookies != null) {
			for (Cookie cookie : cookies) {
				if (CLIENT_ID_COOKIE.equals(cookie.getName()) && clientId.equals(cookie.getValue())) {
					needSetCookie = false;
					break;
				}
			}
		}

		if (needSetCookie && response != null) {
			Cookie clientCookie = new Cookie(CLIENT_ID_COOKIE, clientId);
			clientCookie.setMaxAge(COOKIE_MAX_AGE * 24 * 60 * 60); // 365天
			clientCookie.setPath("/");
			clientCookie.setHttpOnly(false); // 允许JavaScript读取，用于前端传递
			clientCookie.setSecure(false); // 根据实际部署环境调整
			response.addCookie(clientCookie);
		}
	}

	/**
	 * 生成客户端唯一标识
	 */
	private String generateClientId() {
		return "cid_" + UUID.randomUUID().toString().replace("-", "");
	}

	@Override
	public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
			ModelAndView modelAndView) throws Exception {
		String requestType = request.getHeader("X-Requested-With");
		//非ajax请求
		if(!"XMLHttpRequest".equals(requestType)){
			// 工具类
			request.setAttribute("commons", commons);
			// 设置项
			request.setAttribute("options", MaydayConst.OPTIONS);
			// 菜单
			request.setAttribute("menus", MaydayConst.MENUS);
			// 规范地址、描述、分享卡片（header.html 输出）。重定向和错误页不需要。
			if (modelAndView != null && modelAndView.getViewName() != null
					&& !modelAndView.getViewName().startsWith("redirect:")
					&& response.getStatus() < 400) {
				request.setAttribute("seo", SeoMeta.of(request.getRequestURI(), modelAndView.getModel(), MaydayConst.OPTIONS));
			}
		}
	}

	@Override
	public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex)
			throws Exception {
	}
}
