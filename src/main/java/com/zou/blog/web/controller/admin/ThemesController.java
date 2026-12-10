package com.zou.blog.web.controller.admin;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * 后台「外观 → 主题」：七套站点主题的选择页。保存仍走 {@code /admin/option/save}
 * （只提交 blog_theme 一项，由 OptionsController 校验主题 id），保存后整页重载让后台立刻换上新主题。
 */
@Controller
@RequestMapping("/admin/themes")
public class ThemesController extends BaseController {

    @GetMapping
    public String themes() {
        return "admin/admin_themes";
    }
}
