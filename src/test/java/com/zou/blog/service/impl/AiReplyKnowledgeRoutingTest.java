package com.zou.blog.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.service.EmojiService;
import com.zou.blog.service.PreferredAiClient;
import com.zou.blog.service.ImageGenerationResult;
import com.zou.blog.service.CommentImageDataUrlResolver;
import com.zou.blog.mapper.custom.CommentsMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import java.util.Collections;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class AiReplyKnowledgeRoutingTest {
    @Test void aFollowUpCarriesTheActualGeneratedImageAndOriginalDescriptionThroughTheService() {
        AiCommentServiceImpl service=service(new RestTemplate());
        CommentsMapper comments=mock(CommentsMapper.class);PreferredAiClient preferred=mock(PreferredAiClient.class);
        CommentImageDataUrlResolver resolver=mock(CommentImageDataUrlResolver.class);
        Comments original=comment();original.setId(1);original.setContent("生成一张农村夕阳和猫的照片");original.setIsVisible(1);original.setBlogId(1);
        Comments image=comment();image.setId(2);image.setParentId(1);image.setIp("ai:1||3");image.setIsVisible(1);image.setBlogId(1);
        image.setContent("已生成：<img src=\"https://media.example.com/img/cat.jpg\" alt=\"AI生成的图片\">");
        when(comments.selectById(2)).thenReturn(image);when(comments.selectById(1)).thenReturn(original);
        when(resolver.resolveOriginalAll(Collections.singletonList("https://media.example.com/img/cat.jpg")))
                .thenReturn(Collections.singletonList("data:image/png;base64,reference"));
        when(preferred.requestThreadImage(eq("保持构图，把猫换成白猫"),contains("农村夕阳"),eq(1),any(java.util.function.Supplier.class),any(java.util.function.IntConsumer.class)))
                .thenReturn(ImageGenerationResult.generated("https://media.example.com/img/white-cat.jpg"));
        ReflectionTestUtils.setField(service,"commentsMapper",comments);ReflectionTestUtils.setField(service,"preferredAiClient",preferred);
        ReflectionTestUtils.setField(service,"commentImageDataUrlResolver",resolver);
        Comments current=comment();current.setId(3);current.setParentId(2);current.setBlogId(1);current.setContent("保持构图，把猫换成白猫");
        AiReplyResult result=service.generateReply(current,"留言","当前留言所在的文章");
        assertTrue(result.isSuccess(),result.getErrorMessage());assertTrue(result.getReplyContent().contains("white-cat.jpg"));
        verify(preferred).requestThreadImage(eq(current.getContent()),contains("农村夕阳"),eq(1),any(java.util.function.Supplier.class),any(java.util.function.IntConsumer.class));
    }

    @Test void screenshotQuestionUsesTheCurrentIpRegionWithoutGuessingFromAnEarlierImage() {
        AiCommentServiceImpl service = service(new RestTemplate());
        Comments c=comment();c.setContent("猜猜我在哪？");c.setProvince("美国新泽西州皮斯卡特维");
        AiReplyResult result=service.generateReply(c,"留言","上文讨论过乡村、夕阳和猫");
        assertTrue(result.isSuccess());assertEquals("ip-region",result.getModel());
        assertTrue(result.getReplyContent().contains("皮斯卡特维"));assertFalse(result.getReplyContent().contains("乡村"));
    }

    @Test void aRealServiceCallCarriesVerifiedProfileAndRegionAndKeepsTheDetailedAnswer() throws Exception {
        RestTemplate rest=new RestTemplate();MockRestServiceServer server=MockRestServiceServer.bindTo(rest).build();
        ObjectMapper mapper=new ObjectMapper();
        String answer="先把等待超时和任务取消分开处理。\n```java\nif (!future.isDone()) {\n    future.cancel(true);\n}\n```\n任务本身也需要检查中断状态，否则取消等待后仍可能继续执行。";
        com.fasterxml.jackson.databind.node.ObjectNode response=mapper.createObjectNode();
        response.putArray("choices").addObject().putObject("message").put("content",mapper.createObjectNode().put("reply",answer).set("emojis",mapper.createArrayNode()).toString());
        server.expect(anything()).andExpect(content().string(org.hamcrest.Matchers.containsString("Mayday")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("湖南省衡阳市衡阳县")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("203.0.113.1"))))
                .andRespond(withSuccess(response.toString(),MediaType.APPLICATION_JSON));
        Comments c=comment();c.setContent("为什么超时后任务还在执行？");c.setProvince("湖南省衡阳市衡阳县");
        AiReplyResult result=service(rest).generateReply(c,"线程超时","超时与中断是不同机制。");
        assertTrue(result.isSuccess(),result.getErrorMessage());assertEquals(answer,result.getReplyContent());
        server.verify();
    }

    AiCommentServiceImpl service(RestTemplate rest) {
        AiCommentServiceImpl service=new AiCommentServiceImpl();AiCommentProperties props=new AiCommentProperties();
        props.setApiKey("test-key");props.setMaxRetries(1);
        ReflectionTestUtils.setField(service,"aiCommentProperties",props);ReflectionTestUtils.setField(service,"restTemplate",rest);
        ReflectionTestUtils.setField(service,"imageRestTemplate",rest);ReflectionTestUtils.setField(service,"objectMapper",new ObjectMapper());
        EmojiService emojis=mock(EmojiService.class);when(emojis.getAvailableEmojiNames()).thenReturn(Collections.emptySet());
        ReflectionTestUtils.setField(service,"emojiService",emojis);return service;
    }
    Comments comment(){Comments c=new Comments();c.setId(1);c.setParentId(-1);c.setContent("你好");c.setIp("203.0.113.1");return c;}
}
