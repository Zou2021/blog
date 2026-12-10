package com.zou.blog.ui;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 2026-10-08：文章页的 parseAndReplaceEmoji 先把 &lt; &gt; &amp; 解码回尖括号再写回 innerHTML，
 * 评论里写的 <img src=x onerror=…>（服务端存成转义文字）就变成了真标签执行——存储型 XSS。
 * 评论照片、表情包这类安全图片由服务端 CommentContentHtml.normalizeStoredHtml 还原，前端只换 [:表情:] 代码。
 */
class CommentEmojiParseXssContractTest {

    @Test
    void emojiParsersNeverDecodeEscapedMarkupBackIntoHtml() throws IOException {
        for (String js : new String[]{"static/js/comment-emoji-catalog.js", "static/js/comment-replies.js", "static/js/comment-core.js"}) {
            assertThat(TemplateResources.read(js)).as(js)
                    .doesNotContain(".replace(/&lt;/g")
                    .doesNotContain(".replace(/&gt;/g")
                    .doesNotContain(".replace(/&amp;/g");
        }
    }
}
