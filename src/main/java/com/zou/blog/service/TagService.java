package com.zou.blog.service;

import java.util.List;

import com.zou.blog.model.domain.Tag;

public interface TagService {
    /**
     * 查询所有标签
     *
     * @return
     */
    List<Tag> findTags();

    /**
     * 根据tagid查询
     *
     * @param tagId
     * @return
     */
    Tag findByTagId(int tagId);

    /**
     * 保存
     *
     * @param tag
     */
    Tag save(Tag tag) throws Exception;

    /**
     * 修改
     *
     * @param tag
     */
    Tag update(Tag tag) throws Exception;

    /**
     * 删除
     *
     * @param tagId
     */
    void remove(int tagId) throws Exception;

    /**
     * url查询标签是否存在
     *
     * @param tagUrl
     * @return
     */
    Tag findByTagUrl(String tagUrl);

    /**
     * 将文章编辑器提交的标签令牌解析为已持久化的标签 ID。
     * 已有标签令牌为数字 ID，新标签令牌以 {@code new:} 开头。
     *
     * @param tagTokens 文章表单提交的标签令牌
     * @return 去重后的已持久化标签 ID
     */
    Long[] resolveTagIds(String[] tagTokens);
}
