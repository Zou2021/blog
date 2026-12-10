package com.zou.blog.service.impl.aicomment;

import com.zou.blog.model.domain.Comments;
import com.zou.blog.util.CommentContentHtml;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AiImageReplySpacingTest {
    @Test void generatedImagesHaveNoExtraLineBeforeTheDisclosureInStorageWebOrEmail() {
        String image="已按你的描述生成：<br/><img src=\"https://media.example.com/img/cat.jpg\" alt=\"AI生成的图片\" class=\"comment-photo\">";
        for(String ending:new String[]{"","<br/>","\n\n"}) {
            Comments reply=AiReplyGenerator.buildAiReply(new Comments(),image+ending);
            for(String html:new String[]{reply.getContent(),CommentContentHtml.normalizeStoredHtml(reply.getContent()),CommentContentHtml.normalizeForEmail(reply.getContent())}) {
                Element body=Jsoup.parseBodyFragment(html).body();
                assertEquals("img",body.selectFirst("span").previousElementSibling().tagName(),html);
                assertTrue(body.text().contains("以上回复由AI自动生成"));
            }
        }
    }
    @Test void textEmojiAndCodeRepliesKeepTheirOwnDisclosureLine() {
        for(String value:new String[]{"能帮上忙就好！","收到啦 [:smile:]","示例如下：\n```html\n<img alt=\"AI生成的图片\">\n```"}) {
            String html=AiReplyFormat.withDisclaimer(value);
            assertEquals("br",Jsoup.parseBodyFragment(html).selectFirst("span").previousElementSibling().tagName(),html);
        }
    }
}
