package com.zou.blog.web.controller.admin;

import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.zou.blog.model.dto.JsonResult;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.model.enums.MaydayEnums;
import com.zou.blog.service.OptionsService;
import com.zou.blog.util.BlogTheme;
import com.zou.blog.web.interceptor.CsrfInterceptor;

@Controller
@RequestMapping("/admin/option")
public class OptionsController extends BaseController {
	@Autowired
	private OptionsService optionsService;

	/**
	 * 所有设置选项
	 * 
	 * @param model
	 * @return
	 */
	@GetMapping
	public String option(Model model) {
		return "admin/admin_options";
	}

	/**
	 * 保存设置
	 * 
	 * @param map
	 * @return
	 */
	@PostMapping(value = "/save")
	@ResponseBody
	public JsonResult save(@RequestParam Map<String, String> map) {
		String theme = map.get(BlogTheme.OPTION_KEY);
		if (theme != null && !BlogTheme.isValid(theme)) {
			return new JsonResult(false, "未知的主题：" + theme);
		}
		try {
			map.remove(CsrfInterceptor.TOKEN_PARAM);
			optionsService.save(map);
			MaydayConst.replaceOptions(optionsService.selectMap());
		} catch (Exception e) {
			log.error(e.getMessage());
			return new JsonResult(MaydayEnums.PRESERVE_ERROR.isFlag(), MaydayEnums.PRESERVE_ERROR.getMessage());
		}
		return new JsonResult(MaydayEnums.PRESERVE_SUCCESS.isFlag(), MaydayEnums.PRESERVE_SUCCESS.getMessage());
	}
}
