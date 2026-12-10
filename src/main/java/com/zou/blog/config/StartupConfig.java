package com.zou.blog.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.ContextRefreshedEvent;

import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.service.MenuService;
import com.zou.blog.service.OptionsService;
import com.zou.blog.service.ThemeService;

@Configuration
public class StartupConfig implements ApplicationListener<ContextRefreshedEvent> {
	@Autowired
	private OptionsService optionsService;
	@Autowired
	private MenuService menuService;
	@Autowired
	private ThemeService themeService;

	@Override
	public void onApplicationEvent(ContextRefreshedEvent arg0) {
		this.loadOptions();
		this.loadMenus();
		this.loadThemeName();
	}

	/**
	 * 加载设置选项
	 */
	private void loadOptions() {
		MaydayConst.replaceOptions(optionsService.selectMap());
	}

	/**
	 * 加载菜单
	 */
	private void loadMenus() {
		MaydayConst.replaceMenus(menuService.findMenus());
	}
	/**
	 * 加载主题
	 */
	private void loadThemeName() {
		MaydayConst.THEME_NAME=themeService.getEnabledTheme();
	}

}
