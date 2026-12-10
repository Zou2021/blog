package com.zou.blog.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 2026-10-06：除表情包、评论框上传的图片和本站链接外，评论里的网址一律拒绝。 */
class CommentExternalLinksTest {

    @Test
    void uploadedPhotosStickersEmojiAndSiteLinksAreAllowed() {
        String content = "照片<img src=\"https://media.example.com/comment-img/202610/a.jpg\">"
                + "&lt;img src=&quot;https://assets.example.com/comments/b.webp&quot;&gt;"
                + "[:sticker:0123456789abcdef0123456789abcdef:png:]"
                + "<img src=\"https://www.dogetu.com/data/doutula/0123456789abcdef0123456789abcdef.png\">"
                + "<img src=\"http://localhost:8091/static/img/emoji/haha.png\">"
                + "看这篇 http://localhost:8091/post/X6Sdgpa9BY0 和 blog.example.com 首页";
        assertEquals(Collections.emptyList(), CommentExternalLinks.find(content));
    }

    @Test
    void everyOtherLinkIsReportedWhetherImageOrText() {
        String content = "&lt;img src=&quot;https://img1.baidu.com/it/u=1.jpg&quot;&gt;"
                + "加我 http://example.cn/a?b=1，或者 www.spam.com/x 看看。"
                + "FTP ftp://files.example.org/x 也不行；https://media.example.com.evil.com/a 冒充站内也不行";
        assertEquals(Arrays.asList(
                "https://img1.baidu.com/it/u=1.jpg",
                "http://example.cn/a?b=1",
                "www.spam.com/x",
                "ftp://files.example.org/x",
                "https://media.example.com.evil.com/a"), CommentExternalLinks.find(content));
    }

    @Test
    void userInfoTricksDoNotPassAsOwnHosts() {
        assertEquals(Collections.singletonList("http://localhost:8091@evil.com/a"),
                CommentExternalLinks.find("http://localhost:8091@evil.com/a"));
    }

    @Test
    void plainMentionsWithoutSchemeOrWwwAreLeftToTheModel() {
        assertEquals(Collections.emptyList(), CommentExternalLinks.find("Vue.js 和 spring.io 文档都写了"));
    }
}
