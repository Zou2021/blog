package com.zou.blog.web.controller.front;

import com.zou.blog.service.EmojiService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 表情控制器
 * 提供表情相关的API接口
 *
 * @author: 邹祥发
 * @date: 2026/03/20
 */
@RestController
@RequestMapping("/api/emoji")
public class EmojiController {

    @Resource
    private EmojiService emojiService;

    /**
     * 获取所有可用的表情名称列表
     */
    @GetMapping("/list")
    public List<String> getEmojiList() {
        return emojiService.getAvailableEmojiNames()
                .stream()
                .sorted()
                .collect(Collectors.toList());
    }
}
