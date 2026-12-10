package com.zou.blog.service.impl;

import com.zou.blog.service.EmojiService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.Set;

/**
 * 表情服务实现类
 * 从 classpath 静态资源目录读取表情列表
 *
 * @author: 邹祥发
 * @date: 2026/03/20
 */
@Slf4j
@Service
public class EmojiServiceImpl implements EmojiService {

    /**
     * 表情资源在 classpath 中的路径模式
     * Spring Boot 默认将 src/main/resources/static 映射到 classpath:/static/
     */
    private static final String EMOJI_RESOURCE_PATTERN = "classpath:static/img/emoji/*.png";

    @Autowired
    private ResourcePatternResolver resourcePatternResolver;

    /**
     * 指向自身的代理引用。
     *
     * <p>isValidEmoji 必须经它调用 getAvailableEmojiNames()：同类内直接调用会绕过
     * Spring 代理，@Cacheable 静默失效——那样每验证一个表情就要扫一次 classpath
     * 资源，而评论正文里每出现一个 [:表情:] 就会验证一次。@Lazy 用于打破构造期
     * 的自引用。</p>
     */
    @Lazy
    @Autowired
    private EmojiService self;

    @Override
    @Cacheable(value = "emoji", key = "'available_names'")
    public Set<String> getAvailableEmojiNames() {
        Set<String> emojiNames = new HashSet<>();
        try {
            Resource[] resources = resourcePatternResolver.getResources(EMOJI_RESOURCE_PATTERN);
            for (Resource resource : resources) {
                String filename = resource.getFilename();
                if (filename != null && filename.endsWith(".png")) {
                    // 去掉 .png 后缀，得到表情名称
                    String emojiName = filename.substring(0, filename.length() - 4);
                    emojiNames.add(emojiName);
                }
            }
            log.debug("成功读取表情列表，共 {} 个表情", emojiNames.size());
        } catch (Exception e) {
            log.error("读取 classpath 下表情资源失败，路径模式: {}", EMOJI_RESOURCE_PATTERN, e);
        }
        return emojiNames;
    }

    @Override
    public boolean isValidEmoji(String emojiName) {
        if (emojiName == null || emojiName.trim().isEmpty()) {
            return false;
        }
        return self.getAvailableEmojiNames().contains(emojiName);
    }
}