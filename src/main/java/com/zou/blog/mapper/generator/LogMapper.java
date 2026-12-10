package com.zou.blog.mapper.generator;

import com.zou.blog.model.domain.Log;
import com.zou.blog.model.domain.LogExample;
import java.util.List;

public interface LogMapper {
	int insert(Log record);

	List<Log> selectByExample(LogExample example);

}