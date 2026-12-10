package com.zou.blog.web.controller.admin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.util.BlogTheme;
import com.zou.blog.service.LogService;
import com.zou.blog.util.MapCache;

import cn.hutool.core.text.StrBuilder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.servlet.http.HttpServletResponse;

public class BaseController {
	/** 日志 **/
	protected final Logger log = LoggerFactory.getLogger(getClass());
	@Autowired
	protected LogService logService;
	
	protected MapCache cache = MapCache.single();
	// 默认主题
	public static String THEME = "pinghsu";

	/**
	 * 根据主题名称渲染页面
	 *
	 * @param pageName
	 *            pageName
	 * @return 返回拼接好的模板路径
	 */
	public String render(String pageName) {
		// 站点主题（云笺 / 纸墨 / 画报）：BlogThemeModelAdvice 已把本次请求的主题放进请求属性；
		// 主题没有的页面（烟花、纪念日这类自定义页）回退到云笺。见 BlogTheme。
		String theme = null;
		ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
		if (attributes != null) {
			Object resolved = attributes.getRequest().getAttribute(BlogTheme.REQUEST_ATTRIBUTE);
			theme = resolved == null ? null : resolved.toString();
		}
		if (theme == null) {
			theme = BlogTheme.configured();
		}
		return BlogTheme.templateFor(theme, pageName);
	}

	/**
	 * 404页面
	 * 
	 * @return
	 */
	public String render_404() {
		// 以前只换了模板、状态码仍是 200：/robots.txt、/任意不存在的路径都会被当成正常页面收录。
		ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
		if (attributes != null && attributes.getResponse() != null) {
			attributes.getResponse().setStatus(HttpServletResponse.SC_NOT_FOUND);
		}
		return "error/404";
	}
}
