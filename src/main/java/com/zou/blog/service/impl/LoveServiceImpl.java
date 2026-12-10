package com.zou.blog.service.impl;

import com.zou.blog.mapper.custom.LoveMapper;
import com.zou.blog.model.domain.Love;
import com.zou.blog.service.LoveService;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;

@Service
public class LoveServiceImpl implements LoveService {

    @Resource
    private LoveMapper loveMapper;

    @Override
    public int selectCount(int id) {
        Love love = loveMapper.selectById(id);
        // 行不存在时原来会直接 NPE
        return love == null || love.getCount() == null ? 0 : love.getCount();
    }

    @Override
    public int increaseAndGet(int id) {
        loveMapper.increaseCount(id);
        return selectCount(id);
    }

    @Override
    public void update(int id, int count) {
        Love love = new Love();
        love.setId(id);
        love.setCount(count);
        loveMapper.updateById(love);
    }
}
