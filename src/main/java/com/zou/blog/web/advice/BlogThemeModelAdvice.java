package com.zou.blog.web.advice;

import com.zou.blog.service.SiteSidebarService;
import com.zou.blog.util.BlogTheme;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * 每个页面（前台、后台、错误页）都拿到 {@code blogTheme}：模板据此选主题样式表，
 * {@code BaseController#render} 据此选模板目录。见 {@link BlogTheme}。
 */
@ControllerAdvice
public class BlogThemeModelAdvice {

    public static final String MODEL_KEY = BlogTheme.REQUEST_ATTRIBUTE;
    /** 当前请求路径：新主题的导航拿它标「当前页」（Thymeleaf 3.1 不再提供 #request）。 */
    public static final String PATH_KEY = "currentPath";
    /** 流萤与青简共用的侧栏数据，只有相应主题的前台页面才查。 */
    public static final String FIREFLY_KEY = "ff";

    private final SiteSidebarService sidebar;

    public BlogThemeModelAdvice(SiteSidebarService sidebar) {
        this.sidebar = sidebar;
    }

    @ModelAttribute
    public void exposeTheme(HttpServletRequest request, HttpServletResponse response, Model model) {
        String theme = BlogTheme.resolve(request, response);
        request.setAttribute(BlogTheme.REQUEST_ATTRIBUTE, theme);
        model.addAttribute(MODEL_KEY, theme);
        String path = request.getRequestURI();
        model.addAttribute(PATH_KEY, path);
        if ((BlogTheme.FIREFLY.equals(theme) || BlogTheme.JOURNAL.equals(theme))
                && request.getDispatcherType() != javax.servlet.DispatcherType.ERROR
                && path != null && !path.equals("/error") && !path.startsWith("/admin") && !path.startsWith("/api")) {
            model.addAttribute(FIREFLY_KEY, sidebar.snapshot());
        }
    }
}
