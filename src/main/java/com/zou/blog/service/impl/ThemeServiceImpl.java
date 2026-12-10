package com.zou.blog.service.impl;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zou.blog.mapper.custom.ThemeMapperCustom;
import com.zou.blog.mapper.generator.ThemeMapper;
import com.zou.blog.model.domain.Theme;
import com.zou.blog.model.domain.ThemeExample;
import com.zou.blog.model.dto.MaydayConst;
import com.zou.blog.model.enums.ThemeStatus;
import com.zou.blog.service.ThemeService;

import cn.hutool.core.date.DateUtil;

@Service
@Transactional(rollbackFor = RuntimeException.class)
public class ThemeServiceImpl implements ThemeService {
	@Autowired
	private ThemeMapper themeMapper;
	@Autowired
	private ThemeMapperCustom themeMapperCustom;
	@Override
	public PageInfo<Theme> findPageTheme(int page, int limit) {
		PageHelper.startPage(page, limit);
		ThemeExample themeExample = new ThemeExample();
		themeExample.setOrderByClause("id desc");
		List<Theme> lists = themeMapper.selectByExample(themeExample);
		return new PageInfo<>(lists);
	}

	@Override
	public void saveTheme(Theme theme) {
		theme.setCreateTime(DateUtil.date());
		if (theme.getThemeStatus() == null) {
			theme.setThemeStatus(ThemeStatus.THEME_NOT_ENABLED.getValue());
		}
		themeMapper.insertSelective(theme);
	}

	@Override
	public void remove(int id) {
		Theme theme = themeMapper.selectByPrimaryKey(id);
		if (theme != null && Integer.valueOf(ThemeStatus.THEME_ENABLED.getValue()).equals(theme.getThemeStatus())) {
			throw new IllegalStateException("The enabled theme cannot be removed");
		}
		themeMapper.deleteByPrimaryKey(id);
	}

	@Override
	public Theme findByThemeName(String themeName) {
		ThemeExample themeExample = new ThemeExample();
		ThemeExample.Criteria criteria = themeExample.createCriteria();
		criteria.andThemeNameEqualTo(themeName);
		List<Theme> list=themeMapper.selectByExample(themeExample);
		if(list.size()==0) {
			return null;
		}
		return list.get(0);
	}

	@Override
	public void themeEnabled(int id) {
		Theme target = themeMapper.selectByPrimaryKey(id);
		if (target == null) {
			throw new IllegalArgumentException("Theme not found");
		}
		if (Integer.valueOf(ThemeStatus.THEME_ENABLED.getValue()).equals(target.getThemeStatus())) {
			return;
		}
		ThemeExample themeExample = new ThemeExample();
		ThemeExample.Criteria criteria = themeExample.createCriteria();
		criteria.andThemeStatusEqualTo(ThemeStatus.THEME_ENABLED.getValue());
		List<Theme> list=themeMapper.selectByExample(themeExample);
		//把已设置的主题状态改为未启用
		if(list.size()>0){
			for (Theme enabledTheme : list) {
				themeMapperCustom.updateStatus(ThemeStatus.THEME_NOT_ENABLED.getValue(), enabledTheme.getId());
			}
		}
		//修改当前主题为启用
		themeMapperCustom.updateStatus(ThemeStatus.THEME_ENABLED.getValue(),id);
	}

	@Override
	public String getEnabledTheme() {
		ThemeExample themeExample = new ThemeExample();
		ThemeExample.Criteria criteria = themeExample.createCriteria();
		criteria.andThemeStatusEqualTo(ThemeStatus.THEME_ENABLED.getValue());
		List<Theme> list=themeMapper.selectByExample(themeExample);
		if(list.size()>0) {
			return list.get(0).getThemeName();
		}
		return null;
	}

}
