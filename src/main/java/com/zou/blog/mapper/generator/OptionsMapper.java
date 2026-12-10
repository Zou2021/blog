package com.zou.blog.mapper.generator;

import com.zou.blog.model.domain.Options;
import com.zou.blog.model.domain.OptionsExample;
import java.util.List;

public interface OptionsMapper {
	int deleteByPrimaryKey(String optionName);

	int insert(Options record);

	List<Options> selectByExample(OptionsExample example);

	int updateByPrimaryKeySelective(Options record);

}