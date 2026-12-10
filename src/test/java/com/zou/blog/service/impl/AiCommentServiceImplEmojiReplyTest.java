package com.zou.blog.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.service.EmojiService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.Arrays;
import java.util.LinkedHashSet;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
class AiCommentServiceImplEmojiReplyTest {

    @Mock
    private EmojiService emojiService;

    @Test
    void readerEmojiIsExcludedAndSameEmojiResponseIsRetried()
            throws Exception {
        AiCommentProperties properties = new AiCommentProperties();
        properties.setReplyEnabled(true);
        properties.setApiKey("test-zhi-key");
        properties.setBaseUrl("https://zhi-api.com/v1");
        properties.setModel("gpt-6-luna");
        properties.setMaxRetries(1);
        properties.setReplyQualityThreshold(0.6);
        properties.setBloggerName("测试博主");
        properties.setReplyStyle("friendly");

        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andExpect(content().string(
                        containsString("回复时禁止原样复用")))
                .andExpect(content().string(
                        containsString("\"model\":\"gpt-6-luna\"")))
                .andExpect(content().string(
                        not(containsString("<name>sunglasses</name>"))))
                .andExpect(content().string(
                        containsString("<name>smile</name>")))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"message\":{\"content\":"
                                + "\"{\\\"reply\\\":\\\"先从最相关的章节开始，一次消化一个知识点会轻松很多。\\\","
                                + "\\\"emojis\\\":[\\\"sunglasses\\\"]}\"}}]}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andExpect(content().string(
                        containsString("不能复用当前评论中的表情：sunglasses")))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"message\":{\"content\":"
                                + "\"{\\\"reply\\\":\\\"先从最相关的章节开始，一次消化一个知识点会轻松很多。\\\","
                                + "\\\"emojis\\\":[\\\"smile\\\"]}\"}}]}",
                        MediaType.APPLICATION_JSON));

        AiCommentServiceImpl service = new AiCommentServiceImpl();
        ReflectionTestUtils.setField(
                service, "aiCommentProperties", properties);
        ReflectionTestUtils.setField(service, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(
                service, "imageRestTemplate", restTemplate);
        ReflectionTestUtils.setField(
                service, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(service, "emojiService", emojiService);
        when(emojiService.getAvailableEmojiNames()).thenReturn(
                new LinkedHashSet<>(Arrays.asList("sunglasses", "smile")));

        Comments comment = new Comments();
        comment.setId(1001);
        comment.setNickname("读者");
        comment.setEmail("reader@example.com");
        comment.setParentId(-1);
        comment.setContent(
                "一天一篇技术长文，学不过来了"
                        + "<img src=\"http://localhost:8091/static/img/emoji/sunglasses.png\">");

        AiReplyResult result = service.generateReply(
                comment,
                "测试文章",
                "文章建议按照知识点逐步阅读。");

        assertTrue(result.isSuccess());
        assertEquals("gpt-6-luna", result.getModel());
        assertEquals(
                "先从最相关的章节开始，一次消化一个知识点会轻松很多。 [:smile:]",
                result.getReplyContent());
        server.verify();
    }

    /**
     * 2026-10-01 线上：模型回的是「正文 + 末尾一段 {"emojis":[]}」，开头不是 { 被当成纯文本，那一段原样发进了评论。
     */
    @Test
    void emojiJsonTrailingThePlainTextReplyIsStrippedAndItsEmojisKept() throws Exception {
        assertEquals("先从最相关的章节开始，一次消化一个知识点会轻松很多。 [:smile:]",
                replyFor("先从最相关的章节开始，一次消化一个知识点会轻松很多。{\\\"emojis\\\":[\\\"smile\\\"]}"));
        assertEquals("先从最相关的章节开始，一次消化一个知识点会轻松很多。",
                replyFor("先从最相关的章节开始，一次消化一个知识点会轻松很多。 {\\\"emojis\\\": [] }"));
    }

    @Test
    void otherJsonLeftInTheReplyTextIsRejectedAndRetried() throws Exception {
        AiCommentProperties properties = properties();
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andRespond(withSuccess(modelSays(
                        "先从最相关的章节开始，一次消化一个知识点会轻松很多。{\\\"reply\\\":\\\"好\\\"}"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andExpect(content().string(containsString("正文里混进了JSON片段")))
                .andRespond(withSuccess(modelSays(
                        "{\\\"reply\\\":\\\"先从最相关的章节开始，一次消化一个知识点会轻松很多。\\\",\\\"emojis\\\":[]}"),
                        MediaType.APPLICATION_JSON));

        AiReplyResult result = service(properties, restTemplate).generateReply(
                readerComment(), "测试文章", "文章建议按照知识点逐步阅读。");

        assertTrue(result.isSuccess());
        assertEquals("先从最相关的章节开始，一次消化一个知识点会轻松很多。", result.getReplyContent());
        server.verify();
    }

    private String replyFor(String modelContent) throws Exception {
        AiCommentProperties properties = properties();
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andRespond(withSuccess(modelSays(modelContent), MediaType.APPLICATION_JSON));
        AiReplyResult result = service(properties, restTemplate).generateReply(
                readerComment(), "测试文章", "文章建议按照知识点逐步阅读。");
        assertTrue(result.isSuccess(), String.valueOf(result.getErrorMessage()));
        server.verify();
        return result.getReplyContent();
    }

    /** modelContent 是已经按 JSON 字符串转义好的模型输出 */
    private static String modelSays(String modelContent) {
        return "{\"choices\":[{\"message\":{\"content\":\"" + modelContent + "\"}}]}";
    }

    private static AiCommentProperties properties() {
        AiCommentProperties properties = new AiCommentProperties();
        properties.setReplyEnabled(true);
        properties.setApiKey("test-zhi-key");
        properties.setBaseUrl("https://zhi-api.com/v1");
        properties.setModel("gpt-6-luna");
        properties.setMaxRetries(1);
        properties.setReplyQualityThreshold(0.6);
        properties.setBloggerName("测试博主");
        properties.setReplyStyle("friendly");
        return properties;
    }

    private AiCommentServiceImpl service(AiCommentProperties properties, RestTemplate restTemplate) {
        AiCommentServiceImpl service = new AiCommentServiceImpl();
        ReflectionTestUtils.setField(service, "aiCommentProperties", properties);
        ReflectionTestUtils.setField(service, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(service, "imageRestTemplate", restTemplate);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(service, "emojiService", emojiService);
        when(emojiService.getAvailableEmojiNames()).thenReturn(
                new LinkedHashSet<>(Arrays.asList("sunglasses", "smile")));
        return service;
    }

    private static Comments readerComment() {
        Comments comment = new Comments();
        comment.setId(1002);
        comment.setNickname("读者");
        comment.setEmail("reader@example.com");
        comment.setParentId(-1);
        comment.setContent("一天一篇技术长文，学不过来了");
        return comment;
    }
}
