package com.zou.blog.mapper.custom;

import com.zou.blog.model.domain.User;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface UserMapperCustom {

	void updateDatum(User user);

	List<User> findUser();

	User findByUserName(@Param(value = "userName") String userName);
}
