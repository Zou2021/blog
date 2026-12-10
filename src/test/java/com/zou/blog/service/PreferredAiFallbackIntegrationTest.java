package com.zou.blog.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.config.PreferredAiProperties;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.service.image.ArticleImageService;
import com.zou.blog.service.impl.AiChatServiceImpl;
import com.zou.blog.service.impl.AiCommentServiceImpl;
import com.zou.blog.util.CommentContentHtml;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Collections;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class PreferredAiFallbackIntegrationTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void articlePrimaryFailureAutomaticallyUsesBothExistingCredentialsWithinTheSameRequest() {
        Fixture f = new Fixture();
        f.primary.expect(anything()).andRespond(withSuccess(response("{\"requested\":false,\"action\":\"none\",\"category\":\"safe\",\"confidence\":0.99}", "stop"), MediaType.APPLICATION_JSON));
        f.primary.expect(anything()).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        f.legacy.expect(requestTo("https://api.chatanywhere.tech/v1/chat/completions"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer old-primary"))
                .andExpect(content().string(containsString("\"model\":\"deepseek-v4-flash\"")))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        f.legacy.expect(requestTo("https://api.chatanywhere.tech/v1/chat/completions"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer old-secondary"))
                .andRespond(withSuccess(response("原备用模型完整回答", null), MediaType.APPLICATION_JSON));
        assertEquals("原备用模型完整回答", f.article().chat(7, "解释文章结论", Collections.emptyList()));
        f.verify();
    }

    @Test
    void primaryArticleSuccessDoesNotCallLegacyAndPreservesTheAuthoritativeReference() {
        Fixture f = new Fixture();
        f.primary.expect(anything()).andRespond(withSuccess(response("{\"requested\":false,\"action\":\"none\",\"category\":\"safe\",\"confidence\":0.99}", "stop"), MediaType.APPLICATION_JSON));
        f.primary.expect(anything()).andExpect(content().string(containsString("完整权威文章正文")))
                .andRespond(withSuccess(response("首选模型完整回答", "stop"), MediaType.APPLICATION_JSON));
        assertEquals("首选模型完整回答", f.article().chat(7, "解释结论", Collections.emptyList()));
        f.verify();
    }

    @Test
    void malformedPrimaryAuditFallsBackToExistingAuditAndNeverCallsImageGeneration() {
        Fixture f = new Fixture();
        f.primary.expect(anything()).andRespond(withSuccess(response("不是审核JSON", "stop"), MediaType.APPLICATION_JSON));
        f.legacy.expect(requestTo("https://zhi-api.com/v1/chat/completions"))
                .andExpect(content().string(containsString("\"model\":\"gpt-6-luna\"")))
                .andRespond(withSuccess(response("{\"approved\":true,\"confidence\":0.96,\"reason\":\"正常内容\"}", null), MediaType.APPLICATION_JSON));
        assertTrue(f.comments().auditComment(comment("请帮我生成一张猫咪图片")).isApproved());
        verifyNoInteractions(f.images);
        f.verify();
    }

    @Test
    void semanticallyInvalidPreferredReplyFallsBackBeforeExistingValidationAndDoesNotPublishPartialReply() {
        Fixture f = new Fixture();
        f.primary.expect(anything()).andRespond(withSuccess(response("{\"requested\":false,\"action\":\"none\",\"category\":\"safe\",\"confidence\":0.99}","stop"),MediaType.APPLICATION_JSON));
        f.primary.expect(anything()).andRespond(withSuccess(response("{\"reply\":\"太短\",\"emojis\":[]}", "stop"), MediaType.APPLICATION_JSON));
        f.legacy.expect(requestTo("https://zhi-api.com/v1/chat/completions"))
                .andRespond(withSuccess(response("{\"reply\":\"线程等待超时后，后台任务仍需显式取消并检查中断状态。\",\"emojis\":[]}", null), MediaType.APPLICATION_JSON));
        AiReplyResult result = f.comments().generateReply(comment("为什么线程超时后任务还在继续运行？"), "线程超时", "超时与中断");
        assertTrue(result.isSuccess(), result.getErrorMessage());
        assertEquals("gpt-6-luna", result.getModel());
        assertTrue(result.getReplyContent().startsWith("线程等待超时后"));
        assertFalse(result.getReplyContent().contains("太短"));
        f.verify();
    }

    @Test
    void imageFailureReturnsAnHonestFailureWithoutAnUnrelatedTextAnswer() {
        Fixture f = new Fixture();
        f.allowImage();
        f.imagePrimary.expect(anything()).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertTrue(f.article().chat(7, "请生成一张任务示意图", Collections.emptyList()).contains("图片没有生成成功"));
        f.verify();
    }

    @Test
    void imageReplyFailureRemainsRetryableInsteadOfPublishingTextClaimingItCannotDraw() {
        Fixture f = new Fixture();
        f.allowImage();
        f.imagePrimary.expect(anything()).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        AiReplyResult result = f.comments().generateReply(comment("请帮我画一只可爱的小猫"), "绘图", "绘图讨论");
        assertFalse(result.isSuccess());
        assertTrue(result.getErrorMessage().contains("图片没有生成成功"));
        f.verify();
    }

    @Test
    void explicitImageReplyIsStoredAndPassesTheExistingSafeCommentRenderer() throws Exception {
        Fixture f = new Fixture();
        f.allowImage();
        ByteArrayOutputStream image = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpeg", image);
        f.imagePrimary.expect(anything()).andRespond(withSuccess("{\"data\":[{\"b64_json\":\""
                + Base64.getEncoder().encodeToString(image.toByteArray()) + "\"}]}", MediaType.APPLICATION_JSON));
        when(f.images.upload(any())).thenReturn("https://media.example.com/img/requested-cat.jpg");
        AiReplyResult result = f.comments().generateReply(comment("主播主播，可以生成一张在农村、夕阳和猫的照片吗？"));
        assertTrue(result.isSuccess());
        assertEquals("gpt-image-2-codex", result.getModel());
        String safe = CommentContentHtml.normalizeStoredHtml(result.getReplyContent());
        assertTrue(safe.contains("<img src=\"https://media.example.com/img/requested-cat.jpg"), safe);
        verify(f.images).upload(image.toByteArray());
        f.verify();
    }

    private Comments comment(String content) {
        Comments comment = new Comments();
        comment.setId(1001);
        comment.setNickname("读者");
        comment.setContent(content);
        return comment;
    }

    private String response(String text, String finish) {
        ObjectNode response = mapper.createObjectNode();
        ObjectNode choice = response.putArray("choices").addObject();
        choice.putObject("message").put("content", text);
        if (finish != null) choice.put("finish_reason", finish);
        return response.toString();
    }

    private final class Fixture {
        final RestTemplate preferredRest = new RestTemplate();
        final RestTemplate imageRest = new RestTemplate();
        final RestTemplate oldRest = new RestTemplate();
        final MockRestServiceServer primary = MockRestServiceServer.bindTo(preferredRest).build();
        final MockRestServiceServer imagePrimary = MockRestServiceServer.bindTo(imageRest).build();
        final MockRestServiceServer legacy = MockRestServiceServer.bindTo(oldRest).build();
        final ArticleImageService images = mock(ArticleImageService.class);
        final PreferredAiClient preferred;
        Fixture() {
            PreferredAiProperties settings = new PreferredAiProperties();
            settings.setApiKey("test-preferred");
            preferred = new PreferredAiClient(settings, mapper, images, preferredRest, imageRest, () -> 1000L);
        }

        void allowImage() {
            primary.expect(anything()).andRespond(withSuccess(response(
                    "{\"requested\":true,\"action\":\"generate\",\"category\":\"safe\",\"confidence\":0.99,\"prompt\":\"按用户描述生成图片\"}", "stop"), MediaType.APPLICATION_JSON));
        }

        AiChatServiceImpl article() {
            ArticleCustom article = new ArticleCustom();
            article.setId(7);
            article.setArticleTitle("文章标题");
            article.setArticleStatus(0);
            article.setArticleContentMd("完整权威文章正文");
            ArticleService articleService = mock(ArticleService.class);
            when(articleService.findByArticleId(7)).thenReturn(article);
            ArticleAiContextService context = new ArticleAiContextService();
            ReflectionTestUtils.setField(context, "articleService", articleService);
            ReflectionTestUtils.setField(context, "articleContextFormatter", new ArticleContextFormatter());
            AiChatServiceImpl service = new AiChatServiceImpl();
            ReflectionTestUtils.setField(service, "preferredAiClient", preferred);
            ReflectionTestUtils.setField(service, "restTemplate", oldRest);
            ReflectionTestUtils.setField(service, "objectMapper", mapper);
            ReflectionTestUtils.setField(service, "articleAiContextService", context);
            ReflectionTestUtils.setField(service, "apiKey", "old-primary");
            ReflectionTestUtils.setField(service, "fallbackApiKey", "old-secondary");
            ReflectionTestUtils.setField(service, "apiUrl", "https://api.chatanywhere.tech/v1/chat/completions");
            ReflectionTestUtils.setField(service, "model", "deepseek-v4-flash");
            ReflectionTestUtils.setField(service, "maxTokens", 4096);
            ReflectionTestUtils.setField(service, "temperature", 0.7);
            ReflectionTestUtils.setField(service, "enabled", true);
            return service;
        }

        AiCommentServiceImpl comments() {
            AiCommentProperties settings = new AiCommentProperties();
            settings.setApiKey("old-zhi-key");
            settings.setMaxRetries(1);
            settings.setRetryInterval(0);
            settings.setEnableLocalFilter(false);
            EmojiService emojis = mock(EmojiService.class);
            when(emojis.getAvailableEmojiNames()).thenReturn(Collections.emptySet());
            AiCommentServiceImpl service = new AiCommentServiceImpl();
            ReflectionTestUtils.setField(service, "preferredAiClient", preferred);
            ReflectionTestUtils.setField(service, "aiCommentProperties", settings);
            ReflectionTestUtils.setField(service, "restTemplate", oldRest);
            ReflectionTestUtils.setField(service, "imageRestTemplate", oldRest);
            ReflectionTestUtils.setField(service, "objectMapper", mapper);
            ReflectionTestUtils.setField(service, "emojiService", emojis);
            return service;
        }

        void verify() { primary.verify(); imagePrimary.verify(); legacy.verify(); }
    }
}
