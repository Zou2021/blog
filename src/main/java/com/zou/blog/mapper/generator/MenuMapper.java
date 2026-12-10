package com.zou.blog.mapper.generator;

import com.zou.blog.model.domain.Menu;
import com.zou.blog.model.domain.MenuExample;
import java.util.List;

public interface MenuMapper {
	int deleteByPrimaryKey(Integer menuId);

	int insertSelective(Menu record);

	List<Menu> selectByExample(MenuExample example);

	Menu selectByPrimaryKey(Integer menuId);

	int updateByPrimaryKeySelective(Menu record);

}