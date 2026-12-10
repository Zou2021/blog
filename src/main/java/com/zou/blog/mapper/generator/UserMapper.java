package com.zou.blog.mapper.generator;

import com.zou.blog.model.domain.User;

public interface UserMapper {
    int insert(User record);

    int updateByPrimaryKeySelective(User record);

}