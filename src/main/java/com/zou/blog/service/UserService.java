package com.zou.blog.service;

import com.zou.blog.model.domain.User;

import java.util.Date;

public interface UserService {

	void updateDatum(User user) throws Exception;

	User findUser();

	User findByUserName(String userName);

	void updateLoginLastTime(Date date, Integer userId) throws Exception;

	void updateUserNormal(Integer userId) throws Exception;

	Integer updateError() throws Exception;

	void updateLoginEnable(String enable, Integer error) throws Exception;

	void save(User user);
}
