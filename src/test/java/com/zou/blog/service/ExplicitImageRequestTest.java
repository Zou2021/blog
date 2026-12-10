package com.zou.blog.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExplicitImageRequestTest {
    @Test
    void variationsNeedAnAffirmativeInstructionAndSubjectExclusionsDoNotCancelCreation() {
        assertTrue(ExplicitImageRequest.isFollowUp("保持构图，把猫换成白猫"));
        assertTrue(ExplicitImageRequest.isFollowUp("改成下雨天，不要画蛇"));
        assertFalse(ExplicitImageRequest.isFollowUp("不要改成下雨天"));
        assertFalse(ExplicitImageRequest.isFollowUp("换成白猫，算了"));
        assertTrue(ExplicitImageRequest.matches("生成一张猫图，不要画蛇"));
        assertFalse(ExplicitImageRequest.matches("请生成一张猫图，不要再生成了"));
    }

    @Test
    void acceptsOnlyAffirmativeCurrentRequests() {
        for (String value : new String[]{"请生成一张家常菜图片", "帮我画一张猫", "请帮我画一只猫", "画一只猫", "生成图片：夕阳下的湖泊",
                "请根据这篇文章生成一张示意图", "画一张“并发任务执行示意”", "Can you generate an image of a cat?",
                "Please draw a cat", "先解释文章。请生成一张相关插画", "请根据文章画一张流程图",
                "请生成一张写着Java代码的海报", "请生成一张海报，海报上写Java代码",
                "主播主播，可以生成一张在农村、夕阳和猫的照片吗？", "你好呀，能帮我画一只猫吗？",
                "给我来张乡村夕阳图", "农村夕阳和小猫，来一张", "我想要一个小猫头像",
                "把这段描述变成图片", "不要画蛇，帮我画一只猫", "生成一张猫图，不要政治元素",
                "画夕阳和猫", "老哥帮我画乡村的夕阳", "主播主播可以画农村夕阳和猫吗", "I'd like a photo of a cat",
                "请生成一张介绍图片生成原理的海报", "请画一个教程配图"}) {
            assertTrue(ExplicitImageRequest.matches(value), value);
        }
        for (String value : new String[]{null, "", "这张照片里的猫很可爱", "不要生成图片", "不用画图了",
                "如何生成一张图片", "这篇文章讨论生成图片的原理", "生成图片需要哪些模型？",
                "<blockquote>请生成一张猫图</blockquote>这段话是什么意思", "`请生成图片`是什么意思",
                "```text\n生成图片\n```", "“请生成图片”是一个示例", "How to generate an image?",
                "请生成一个Java类", "帮我制作一个网站", "生成一个100字摘要", "生成一张数据库表",
                "请生成一段图片处理代码", "生成一个图片提示词", "Create image processing code", "Generate a prompt for an image",
                "请生成一个图片处理程序，代码用 Java", "请生成一篇介绍AI图片生成的文章，1000字",
                "请生成一张图片的提示词，中文的", "画一下图片上传接口的实现", "请生成图片，但是不要真的生成",
                "&lt;pre&gt;\n请生成一张猫图\n&lt;/pre&gt;", "请生成图片，但我不是真的要生成"}) {
            assertFalse(ExplicitImageRequest.matches(value), value);
        }
    }
}
