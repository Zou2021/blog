package com.zou.blog.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.service.CommentImageDataUrlResolver;
import com.zou.blog.service.EmojiService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
class AiCommentServiceImplConversationImageTest {

    @Mock
    private EmojiService emojiService;

    @Mock
    private CommentsMapper commentsMapper;

    @Mock
    private CommentImageDataUrlResolver imageResolver;

    @Test
    void preservesRolesParticipantsAndOwnedImagesAcrossAComplexReplyChain()
            throws Exception {
        AiCommentProperties properties = properties();
        ObjectMapper objectMapper = new ObjectMapper();
        String rootImage = "https://media.example.com/comments/root.png";
        String bImage = "https://assets.example.com/comments/b.webp";

        Comments aRoot = readerComment(
                100, -1, "A", "a@example.com",
                "A的原始截图<img src=\"" + rootImage + "\">");
        aRoot.getReplyComments().add(readerComment(
                999, 100, "旁支用户", "sibling@example.com",
                "SIBLING_SHOULD_NOT_APPEAR"));
        Comments aiForA = aiComment(200, 100, "AI回复A");
        Comments b = readerComment(
                300, 200, "B", "b@example.com",
                "B补充截图<img src=\"" + bImage + "\">");
        Comments aiForB = aiComment(400, 300, "AI回复B");
        Comments aAgain = readerComment(
                500, 400, "A", "a@example.com", "A再次参与讨论");
        Comments aiForAAgain = aiComment(600, 500, "AI再次回复A");
        Comments c = readerComment(
                700, 600, "C", "c@example.com", "C继续追问阵容哪边更强?");

        when(commentsMapper.selectById(600)).thenReturn(aiForAAgain);
        when(commentsMapper.selectById(500)).thenReturn(aAgain);
        when(commentsMapper.selectById(400)).thenReturn(aiForB);
        when(commentsMapper.selectById(300)).thenReturn(b);
        when(commentsMapper.selectById(200)).thenReturn(aiForA);
        when(commentsMapper.selectById(100)).thenReturn(aRoot);
        when(emojiService.getAvailableEmojiNames())
                .thenReturn(Collections.emptySet());
        when(imageResolver.resolveAll(Arrays.asList(rootImage, bImage)))
                .thenReturn(Arrays.asList(
                        "data:image/png;base64,QUlNQUdF",
                        "data:image/webp;base64,QklNQUdF"));

        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andExpect(request -> assertComplexConversationRequest(
                        objectMapper,
                        new String(
                                ((ByteArrayOutputStream) request.getBody())
                                        .toByteArray(),
                                StandardCharsets.UTF_8)))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"message\":{\"content\":"
                                + "\"{\\\"reply\\\":\\\"结合A和B提供的截图，左侧阵容的控制与持续输出更完整。\\\","
                                + "\\\"emojis\\\":[]}\"}}]}",
                        MediaType.APPLICATION_JSON));

        AiCommentServiceImpl service = service(
                properties, objectMapper, restTemplate);
        AiReplyResult result = service.generateReply(
                c,
                "阵容复盘",
                "所有结论都应以图片可见内容为准。");

        assertTrue(result.isSuccess());
        assertEquals("gpt-6-luna", result.getModel());
        server.verify();
    }

    /**
     * 线上 2026-09-24：A 发帖带图，B 回复 A 并附了自己的晚霞照，A 再回复 B 说“好看”（没附图）。
     * 三人昵称都是“Mayday”，各楼层又都是 user 消息，AI 回 A：“你这张粉色晚霞也很能打”。
     * 每张图都要标出发布者，当前楼层要写明回复的是谁、自己附了几张图。
     */
    @Test
    void marksWhoPostedEachImageSoAnotherReadersPhotoIsNotCreditedToTheCurrentCommenter()
            throws Exception {
        AiCommentProperties properties = properties();
        ObjectMapper objectMapper = new ObjectMapper();
        String aImage = "https://media.example.com/comment-img/a-clouds.jpg";
        String bImage = "https://media.example.com/comment-img/b-sunset.jpg";

        Comments aRoot = readerComment(
                2629, -1, "Mayday", "a@qq.com",
                "吓哭<img src=\"" + aImage + "\">");
        Comments b = readerComment(
                2631, 2629, "Mayday", "b@qq.com",
                "陪一张<img src=\"" + bImage + "\">");
        Comments aAgain = readerComment(
                2632, 2631, "Mayday", "a@qq.com", "好看");

        when(commentsMapper.selectById(2631)).thenReturn(b);
        when(commentsMapper.selectById(2629)).thenReturn(aRoot);
        when(emojiService.getAvailableEmojiNames())
                .thenReturn(Collections.emptySet());
        when(imageResolver.resolveAll(Arrays.asList(bImage, aImage)))
                .thenReturn(Arrays.asList(
                        "data:image/jpeg;base64,QlNVTlNFVA==",
                        "data:image/jpeg;base64,QUNMT1VEUw=="));

        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andExpect(request -> {
                    JsonNode messages = objectMapper.readTree(new String(
                            ((ByteArrayOutputStream) request.getBody()).toByteArray(),
                            StandardCharsets.UTF_8)).path("messages");
                    assertEquals(5, messages.size());
                    assertTrue(messageText(messages.get(0)).contains("image-owner"));
                    assertTrue(messageText(messages.get(0)).contains("昵称相同不代表是同一个人"));

                    String aRootTurn = messageText(messages.get(2));
                    assertTrue(aRootTurn.contains("participant=\"reader-1\""));
                    assertTrue(aRootTurn.contains("<image-owner participant=\"reader-1\" "
                            + "comment-id=\"2629\" current-commenter=\"true\"/>"));

                    String bTurn = messageText(messages.get(3));
                    assertTrue(bTurn.contains("participant=\"reader-2\""));
                    assertTrue(bTurn.contains("<image-owner participant=\"reader-2\" "
                            + "comment-id=\"2631\" current-commenter=\"false\"/>"));

                    String currentTurn = messageText(messages.get(4));
                    assertTrue(currentTurn.contains("participant=\"reader-1\" current=\"true\" "
                            + "reply-to=\"reader-2\" own-images=\"0\""));
                    assertFalse(currentTurn.contains("<image-owner"));
                })
                .andRespond(withSuccess(
                        "{\"choices\":[{\"message\":{\"content\":"
                                + "\"{\\\"reply\\\":\\\"这张晚霞确实好看，路灯一亮氛围就出来了。\\\","
                                + "\\\"emojis\\\":[]}\"}}]}",
                        MediaType.APPLICATION_JSON));

        AiReplyResult result = service(properties, objectMapper, restTemplate)
                .generateReply(aAgain, "【更新日志】", "博客的更新记录。");

        assertTrue(result.isSuccess());
        server.verify();
    }

    /**
     * 2026-10-06：同一楼里多位读者、多个分支来回讨论时，AI 要看到整楼（以前只沿父链往上取，旁支一条都看不到）。
     * 当前评论之后的、没审核通过的不算；回复链与旁支都按时间顺序排；reply-to 按 parent_id 对上。
     */
    @Test
    void seesTheWholeFloorAcrossReadersAndBranchesInTimeOrder() throws Exception {
        AiCommentProperties properties = properties();
        ObjectMapper objectMapper = new ObjectMapper();
        Comments root = readerComment(100, -1, "A", "a@qq.com", "RDB 和 AOF 线上怎么选？");
        root.setBlogId(7);
        Comments aiForRoot = aiComment(200, 100, "看能接受丢多少数据");
        Comments b = readerComment(300, 100, "B", "b@qq.com", "我们线上用混合持久化");
        Comments hidden = readerComment(450, 100, "广告", "x@qq.com", "HIDDEN_PENDING_SHOULD_NOT_APPEAR");
        hidden.setIsVisible(0);
        Comments later = readerComment(700, 100, "E", "e@qq.com", "LATER_SHOULD_NOT_APPEAR");
        Comments c = readerComment(400, 300, "C", "c@qq.com", "混合持久化重启快吗？");
        Comments d = readerComment(500, 200, "D", "d@qq.com", "everysec 最多丢多少？");
        Comments current = readerComment(600, 400, "B", "b@qq.com", "重启很快，你可以试试");
        for (Comments comment : Arrays.asList(root, aiForRoot, b, hidden, later, c, d, current)) {
            comment.setBlogId(7);
        }

        when(commentsMapper.selectById(400)).thenReturn(c);
        when(commentsMapper.selectById(300)).thenReturn(b);
        when(commentsMapper.selectById(100)).thenReturn(root);
        when(commentsMapper.findThreadId(600)).thenReturn(100);
        when(commentsMapper.selectList(org.mockito.ArgumentMatchers.any()))
                .thenReturn(Arrays.asList(aiForRoot, b, hidden, later))
                .thenReturn(Arrays.asList(d, c))
                .thenReturn(Collections.singletonList(current))
                .thenReturn(Collections.emptyList());
        when(emojiService.getAvailableEmojiNames()).thenReturn(Collections.emptySet());

        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        server.expect(requestTo(properties.getChatCompletionsUrl()))
                .andExpect(request -> {
                    String body = new String(((ByteArrayOutputStream) request.getBody()).toByteArray(),
                            StandardCharsets.UTF_8);
                    JsonNode messages = objectMapper.readTree(body).path("messages");
                    assertTrue(messageText(messages.get(0)).contains("其他分支仅帮助理解讨论背景"));
                    StringBuilder order = new StringBuilder();
                    for (int i = 2; i < messages.size(); i++) {
                        java.util.regex.Matcher m = java.util.regex.Pattern
                                .compile("comment-id=\"(\\d+)\"").matcher(messageText(messages.get(i)));
                        assertTrue(m.find());
                        order.append(m.group(1)).append(' ');
                    }
                    assertEquals("100 200 300 400 500 600 ", order.toString());
                    assertEquals("assistant", messages.get(3).path("role").asText());
                    assertFalse(body.contains("HIDDEN_PENDING_SHOULD_NOT_APPEAR"));
                    assertFalse(body.contains("LATER_SHOULD_NOT_APPEAR"));
                    String currentTurn = messageText(messages.get(messages.size() - 1));
                    String cTurn = messageText(messages.get(5));
                    java.util.regex.Matcher cParticipant = java.util.regex.Pattern
                            .compile("participant=\"(reader-\\d+)\"").matcher(cTurn);
                    assertTrue(cParticipant.find());
                    assertTrue(currentTurn.contains("reply-to=\"" + cParticipant.group(1) + "\""), currentTurn);
                })
                .andRespond(withSuccess(
                        "{\"choices\":[{\"message\":{\"content\":"
                                + "\"{\\\"reply\\\":\\\"混合持久化重启确实快，AOF 重写那段可以留意一下。\\\","
                                + "\\\"emojis\\\":[]}\"}}]}",
                        MediaType.APPLICATION_JSON));

        AiReplyResult result = service(properties, objectMapper, restTemplate)
                .generateReply(current, "Redis 持久化", "RDB 与 AOF。");

        assertTrue(result.isSuccess());
        server.verify();
    }

    /** 消息正文：纯文本 content 原样返回，多段 content 把各段 text 拼起来。 */
    private String messageText(JsonNode message) {
        JsonNode content = message.path("content");
        if (!content.isArray()) {
            return content.asText();
        }
        StringBuilder text = new StringBuilder();
        for (JsonNode part : content) {
            text.append(part.path("text").asText()).append('\n');
        }
        return text.toString();
    }

    private void assertComplexConversationRequest(
            ObjectMapper objectMapper,
            String requestBody) throws IOException {
        JsonNode messages = objectMapper.readTree(requestBody).path("messages");
        assertEquals("gpt-6-luna",
                objectMapper.readTree(requestBody).path("model").asText());
        assertTrue(objectMapper.readTree(requestBody).has("max_tokens"));
        assertTrue(objectMapper.readTree(requestBody).has("temperature"));
        assertEquals(9, messages.size());
        assertFalse(requestBody.contains("SIBLING_SHOULD_NOT_APPEAR"));

        assertRole(messages, 0, "system");
        assertRole(messages, 1, "user");
        assertFalse(messages.get(1).path("content").asText()
                .contains("<conversation>"));

        assertRoleAndTurn(messages, 2, "user", 100, "reader-1");
        assertTrue(messages.get(2).toString()
                .contains("data:image/png;base64,QUlNQUdF"));

        assertRoleAndTurn(messages, 3, "assistant", 200, "assistant");

        assertRoleAndTurn(messages, 4, "user", 300, "reader-2");
        assertTrue(messages.get(4).toString()
                .contains("data:image/webp;base64,QklNQUdF"));

        assertRoleAndTurn(messages, 5, "assistant", 400, "assistant");
        assertRoleAndTurn(messages, 6, "user", 500, "reader-1");
        assertRoleAndTurn(messages, 7, "assistant", 600, "assistant");
        assertRoleAndTurn(messages, 8, "user", 700, "reader-3");
        assertTrue(messages.get(8).toString().contains("current=\\\"true\\\""));
    }

    private void assertRole(
            JsonNode messages,
            int index,
            String expectedRole) {
        assertEquals(expectedRole, messages.get(index).path("role").asText());
    }

    private void assertRoleAndTurn(
            JsonNode messages,
            int index,
            String expectedRole,
            int commentId,
            String participant) {
        assertRole(messages, index, expectedRole);
        String message = messages.get(index).toString();
        assertTrue(message.contains("comment-id=\\\"" + commentId + "\\\""));
        assertTrue(message.contains("participant=\\\"" + participant + "\\\""));
    }

    private AiCommentProperties properties() {
        AiCommentProperties properties = new AiCommentProperties();
        properties.setReplyEnabled(true);
        properties.setApiKey("test-zhi-key");
        properties.setBaseUrl("https://zhi-api.com/v1");
        properties.setModel("gpt-6-luna");
        properties.setMaxRetries(1);
        properties.setReplyQualityThreshold(0.0);
        return properties;
    }

    private AiCommentServiceImpl service(
            AiCommentProperties properties,
            ObjectMapper objectMapper,
            RestTemplate restTemplate) {
        AiCommentServiceImpl service = new AiCommentServiceImpl();
        ReflectionTestUtils.setField(service, "aiCommentProperties", properties);
        ReflectionTestUtils.setField(service, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(
                service, "imageRestTemplate", restTemplate);
        ReflectionTestUtils.setField(service, "objectMapper", objectMapper);
        ReflectionTestUtils.setField(service, "emojiService", emojiService);
        ReflectionTestUtils.setField(service, "commentsMapper", commentsMapper);
        ReflectionTestUtils.setField(
                service, "commentImageDataUrlResolver", imageResolver);
        return service;
    }

    private Comments readerComment(
            int id,
            int parentId,
            String nickname,
            String email,
            String content) {
        Comments comment = visibleComment(id, parentId, nickname, content);
        comment.setEmail(email);
        return comment;
    }

    private Comments aiComment(int id, int parentId, String content) {
        Comments comment = visibleComment(id, parentId, "AI小助手", content);
        comment.setEmail("owner@example.invalid");
        comment.setIp("ai:59.51.13.44");
        return comment;
    }

    private Comments visibleComment(
            int id,
            int parentId,
            String nickname,
            String content) {
        Comments comment = new Comments();
        comment.setId(id);
        comment.setParentId(parentId);
        comment.setNickname(nickname);
        comment.setContent(content);
        comment.setIsVisible(1);
        return comment;
    }
}
