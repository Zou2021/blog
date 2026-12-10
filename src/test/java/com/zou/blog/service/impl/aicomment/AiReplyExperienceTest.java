package com.zou.blog.service.impl.aicomment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.util.CommentContentHtml;
import org.junit.jupiter.api.Test;
import org.jsoup.Jsoup;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class AiReplyExperienceTest {
    final ObjectMapper mapper = new ObjectMapper();
    boolean valid(String text,AiReplyDraft.Category category) {
        return AiReplyDraft.validate(AiReplyDraft.parse("{\"reply\":"+quote(text)+",\"emojis\":[]}",mapper),Collections.emptySet(),Collections.emptySet(),category).isValid();
    }
    String quote(String text) { try{return mapper.writeValueAsString(text);}catch(Exception e){throw new RuntimeException(e);} }

    @Test void shortRepliesDoNotPadAndTechnicalRepliesKeepCodeIndentation() {
        assertTrue(valid("哈哈",AiReplyDraft.Category.PURE_EMOJI));
        assertTrue(valid("不客气",AiReplyDraft.Category.PRAISE_OR_THANKS));
        assertFalse(valid(String.join("",Collections.nCopies(90,"好")),AiReplyDraft.Category.PRAISE_OR_THANKS));
        String technical="先判断任务是否完成，再处理超时。\n```java\nif (ready) {\n    run();\n}\n```\n超时只结束等待，不会自动停止后台任务。";
        assertTrue(valid(technical,AiReplyDraft.Category.QUESTION));
        String parsed=AiReplyDraft.compose(AiReplyDraft.parse("{\"reply\":"+quote(technical)+",\"emojis\":[]}",mapper));
        assertEquals(technical,parsed);
        assertFalse(valid("解释如下\n```java\nrun();",AiReplyDraft.Category.QUESTION));
    }

    @Test void codeRemainsLiteralOnWebAndInEmailEvenWithImagesScriptsAndClosingTags() {
        String source="代码示例如下：\n```html\n<img src=\"https://media.example.com/x.jpg\" onerror=\"alert(1)\">\n<script>alert(1)</script>\n</code></pre>\n```\n这些内容应显示为代码。";
        String html=AiReplyFormat.render(source);
        for(String normalized:Arrays.asList(CommentContentHtml.normalizeStoredHtml(html),CommentContentHtml.normalizeForEmail(html))) {
            assertEquals(0,Jsoup.parse(normalized).select("img,script,[onerror]").size(),normalized);
            assertTrue(Jsoup.parse(normalized).select("pre code").text().contains("<script>"),normalized);
        }
    }

    @Test void jsonAndEmojiSyntaxInsideCodeAreNotTreatedAsProviderMetadata() {
        String text="这是合法的 JSON 示例：\n```json\n{\"reply\":\"[:smile:]\",\"emojis\":[]}\n```\n字段内容只是示例。";
        AiReplyDraft.Payload result=AiReplyDraft.parse("{\"reply\":"+quote(text)+",\"emojis\":[]}",mapper);
        assertEquals(text,AiReplyDraft.compose(result));
        assertTrue(AiReplyDraft.validate(result,Collections.emptySet(),Collections.emptySet(),AiReplyDraft.Category.QUESTION).isValid());
    }

    @Test void promisesEchoesAndCannedThanksCannotPassAsUsefulAnswers() {
        assertFalse(valid("我已经修复了问题，今晚就给你上线。",AiReplyDraft.Category.CORRECTION));
        assertFalse(valid("我写这篇文章的时候也发现了这个问题。",AiReplyDraft.Category.CASUAL));
        assertTrue(valid("我不能替博主承诺今晚修复，需要先核对具体代码。",AiReplyDraft.Category.CORRECTION));
        assertTrue(valid("这篇文章不是我写的，不能假装知道博主当时的经历。",AiReplyDraft.Category.CASUAL));
        assertFalse(valid("不能承诺今晚修复，但明天我会修复。",AiReplyDraft.Category.CORRECTION));
        assertTrue(AiReplyDraft.evaluateQuality("感谢你的留言！","为什么请求超时？",AiReplyDraft.Category.QUESTION)<.6);
        assertTrue(AiReplyDraft.evaluateQuality("为什么请求超时？","为什么请求超时？",AiReplyDraft.Category.QUESTION)<.6);
        String answer="超时只结束当前等待，后台任务可能仍在执行。需要单独取消任务，并让任务响应中断。";
        CommentThreadContext.Entry prior=new CommentThreadContext.Entry(1,-1,"AI小助手",answer,Collections.emptyList(),1,"ai",true,true);
        assertTrue(AiReplyDraft.evaluateQuality(answer,"那后台任务呢？",AiReplyDraft.Category.QUESTION,Collections.singletonList(prior))<.6);
    }

    @Test void locationUsesOnlyCurrentParsedRegionNotTheGeneratedSceneOrAssistantLocation() {
        Comments c=new Comments();c.setContent("猜猜我在哪？");c.setProvince("美国新泽西州皮斯卡特维");
        String answer=CommentReplyKnowledge.locationReply(c);
        assertTrue(answer.contains(c.getProvince()));assertTrue(answer.contains("不能确定"));assertFalse(answer.contains("夕阳"));
        c.setProvince(null);assertTrue(CommentReplyKnowledge.locationReply(c).contains("没有可用"));
        c.setContent("我在哪段代码里配置超时？");assertNull(CommentReplyKnowledge.locationReply(c));
    }

    @Test void wireContextContainsRegionAndPathLabelsButNoRawIpOrEmail() {
        Comments c=new Comments();c.setId(3);c.setParentId(2);c.setNickname("读者");c.setEmail("private@example.com");
        c.setIp("guest:203.0.113.10||2");c.setProvince("湖南省衡阳市衡阳县");c.setContent("怎么设置超时？");
        CommentThreadContext.Entry side=new CommentThreadContext.Entry(1,-1,"其他人","无关的旅行计划",Collections.emptyList(),1,"other",false,false);
        ArrayNode messages=mapper.createArrayNode();AiChatMessages.appendReplyConversation(messages,"context",Collections.singletonList(side),c,Collections.emptyList(),Collections.emptyList());
        String body=messages.toString();assertTrue(body.contains("湖南省衡阳市衡阳县"));assertTrue(body.contains("reply-path"));
        assertFalse(body.contains("203.0.113.10"));assertFalse(body.contains("private@example.com"));
        String system=AiCommentPrompts.replySystem(new AiCommentProperties(),false,AiReplyDraft.Category.CASUAL);
        assertTrue(system.contains("Mayday"));assertFalse(system.contains("今晚就给它"));
    }

    @Test void conversationsBetweenReadersStayHumanUnlessAssistantIsAddressed() {
        Comments a=new Comments(),b=new Comments();a.setId(1);a.setIp("guest:1");a.setEmail("a@example.com");
        b.setId(2);b.setParentId(1);b.setEmail("b@example.com");b.setContent("下次一起出去玩吧");
        assertFalse(CommentReplyPolicy.shouldReply(b,a));b.setContent("AI小助手，解释一下这里的配置");assertTrue(CommentReplyPolicy.shouldReply(b,a));
        b.setContent("换成下雨天");a.setIp("ai:1");assertTrue(CommentReplyPolicy.shouldReply(b,a));
    }

    @Test void imageReferencesOnlyUseTheDirectReplyPathAndAreNotThemselvesAuthorization() {
        Comments c=new Comments();c.setContent("保持构图，把猫换成橘猫");
        CommentThreadContext.Entry original=new CommentThreadContext.Entry(1,-1,"读者","画一张农村夕阳和猫的照片",Collections.emptyList(),3,"reader",false,true);
        CommentThreadContext.Entry generated=new CommentThreadContext.Entry(2,1,"AI小助手","已生成",Collections.singletonList("https://media.example.com/img/cat.jpg"),2,"ai",true,true);
        CommentThreadContext.Entry unrelated=new CommentThreadContext.Entry(3,1,"AI小助手","其它图",Collections.singletonList("https://media.example.com/img/other.jpg"),1,"ai",true,false);
        CommentImageRequestContext result=CommentImageRequestContext.resolve(c,Arrays.asList(original,generated,unrelated));
        assertEquals(generated.imageUrls.get(0),result.getImageUrl());assertTrue(result.getDescription().contains("农村夕阳"));
        c.setContent("不要生成图片");assertNotNull(CommentImageRequestContext.resolve(c,Arrays.asList(original,generated)));
        c.setContent("改成下雨天");assertNull(CommentImageRequestContext.resolve(c,Collections.singletonList(unrelated)));
    }
    @Test void currentUploadsTakePriorityAndAnExplicitRegenerateKeepsThePreviousPicture() {
        Comments current=new Comments();current.setContent("一股豆包味，重新生成");
        CommentThreadContext.Entry image=new CommentThreadContext.Entry(2,1,"AI","图片",Collections.singletonList("https://media.example.com/img/previous.png"),1,"ai",true,true);
        assertEquals(image.imageUrls,CommentImageRequestContext.resolve(current,Collections.singletonList(image)).getImageUrls());
        current.setContent("参考这些配色做新图<img src=\"https://media.example.com/img/new.png\"><img src=\"https://assets.example.com/second.png\">");
        assertEquals(Arrays.asList("https://media.example.com/img/new.png","https://assets.example.com/second.png"),CommentImageRequestContext.resolve(current,Collections.singletonList(image)).getImageUrls());
    }

}
