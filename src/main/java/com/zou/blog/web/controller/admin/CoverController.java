package com.zou.blog.web.controller.admin;

import com.zou.blog.service.cover.CoverListingException;
import com.zou.blog.service.cover.QiniuCoverService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 文章「选择缩略图」弹窗：直接列出七牛 blog_cover/ 目录。
 *
 * <p>和旧的 /admin/profile/openChoice 分开：旧选择器还服务于站点 logo、头像和自建页面，
 * 它列的是早已不存在的本地附件（/upload/...，全部 404），这里只接管文章缩略图。</p>
 */
@Controller
@RequestMapping("/admin/cover")
public class CoverController {

    /** 目标输入框的 id 会写回父页面，只接受普通标识符，杜绝拼进选择器或脚本。 */
    private static final Pattern TARGET_ID = Pattern.compile("[A-Za-z][A-Za-z0-9_-]{0,63}");
    private static final int MAX_SELECTED_LENGTH = 1024;

    private final QiniuCoverService coverService;

    public CoverController(QiniuCoverService coverService) {
        this.coverService = coverService;
    }

    @GetMapping("/choice/{target}")
    public String choice(@PathVariable String target,
                         @RequestParam(value = "selected", required = false) String selected,
                         @RequestParam(value = "refresh", defaultValue = "false") boolean refresh,
                         Model model) {
        if (!TARGET_ID.matcher(target).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效的目标输入框");
        }
        String current = selected == null ? "" : selected.trim();
        if (current.length() > MAX_SELECTED_LENGTH) {
            current = "";
        }
        List<QiniuCoverService.Cover> covers;
        try {
            covers = coverService.listCovers(refresh);
        } catch (CoverListingException e) {
            covers = Collections.emptyList();
            model.addAttribute("error", e.getMessage());
        }
        model.addAttribute("target", target);
        model.addAttribute("selected", current);
        model.addAttribute("covers", covers);
        return "admin/part/open_cover_choice";
    }
}
