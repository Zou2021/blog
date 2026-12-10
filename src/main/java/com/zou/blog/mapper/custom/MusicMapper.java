package com.zou.blog.mapper.custom;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zou.blog.model.domain.Music;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface MusicMapper extends BaseMapper<Music> {
}
