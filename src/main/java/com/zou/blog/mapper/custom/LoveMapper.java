package com.zou.blog.mapper.custom;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zou.blog.model.domain.Love;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface LoveMapper extends BaseMapper<Love> {

    /**
     * 访问次数原子自增。
     *
     * <p>不要"读出旧值 -> 加一 -> 回写"：并发访问会基于同一个旧值互相覆盖，计数丢失。
     * count 在 MySQL 中是非保留关键字，这里仍加反引号以免歧义。</p>
     */
    @Update("UPDATE love SET `count` = `count` + 1 WHERE id = #{id}")
    int increaseCount(@Param("id") int id);
}
