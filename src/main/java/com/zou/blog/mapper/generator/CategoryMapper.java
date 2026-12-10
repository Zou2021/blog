package com.zou.blog.mapper.generator;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zou.blog.model.domain.Category;
import com.zou.blog.model.domain.CategoryExample;
import java.util.List;

public interface CategoryMapper extends BaseMapper<Category> {
	long countByExample(CategoryExample example);

	int deleteByExample(CategoryExample example);

	int deleteByPrimaryKey(Integer categoryId);

	int insert(Category record);

	List<Category> selectByExample(CategoryExample example);

	Category selectByPrimaryKey(Integer categoryId);

	int updateByPrimaryKeySelective(Category record);

}