package com.zou.blog.mapper.generator;

import com.zou.blog.model.domain.Theme;
import com.zou.blog.model.domain.ThemeExample;
import java.util.List;

public interface ThemeMapper {
	int deleteByPrimaryKey(Integer id);

	int insertSelective(Theme record);

	List<Theme> selectByExample(ThemeExample example);

	Theme selectByPrimaryKey(Integer id);

}