package com.zou.blog.mapper.generator;

import com.zou.blog.model.domain.Link;
import com.zou.blog.model.domain.LinkExample;
import java.util.List;

public interface LinkMapper {
	int deleteByPrimaryKey(Integer linkId);

	int insertSelective(Link record);

	List<Link> selectByExample(LinkExample example);

	Link selectByPrimaryKey(Integer linkId);

	int updateByPrimaryKeySelective(Link record);

}