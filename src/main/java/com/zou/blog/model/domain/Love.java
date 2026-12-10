package com.zou.blog.model.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * @author: 邹祥发
 * @date: 2023/4/21 15:01
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@TableName("love")
public class Love implements Serializable {
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;
    private Integer count;
}
