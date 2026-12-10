package com.zou.blog.service;

import org.springframework.transaction.annotation.Transactional;

public interface LoveService {
    @Transactional(rollbackFor = RuntimeException.class)

    /**
     * 查询访问次数
     */
    int selectCount(int id);

    /**
     * 更新访问次数
     *
     * @param id
     * @param count
     */
    void update(int id, int count);

    /**
     * 访问次数自增并返回自增后的值
     *
     * @param id 计数器ID
     * @return 自增后的访问次数
     */
    int increaseAndGet(int id);
}
