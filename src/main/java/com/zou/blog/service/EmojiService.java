package com.zou.blog.service;

import java.util.Set;

/**
 * 表情服务接口
 * 提供表情相关的统一访问接口
 *
 * @author: 邹祥发
 * @date: 2026/03/20
 */
public interface EmojiService {

    /**
     * 获取所有可用的表情名称
     *
     * @return 表情名称集合
     */
    Set<String> getAvailableEmojiNames();

    /**
     * 验证表情名称是否有效
     *
     * @param emojiName 表情名称
     * @return 是否有效
     */
    boolean isValidEmoji(String emojiName);
}
