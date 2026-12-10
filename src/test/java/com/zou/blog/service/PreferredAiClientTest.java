package com.zou.blog.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zou.blog.config.PreferredAiProperties;
import com.zou.blog.service.image.ArticleImageService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.SocketTimeoutException;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicLong;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class PreferredAiClientTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void failureCoolsDownAndRecoversWithoutLeakingPartialOrInvalidContent() {
        Fixture f = new Fixture();
        f.textServer.expect(requestTo("https://ai.example.invalid/v1/chat/completions"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer private-test-key"))
                .andExpect(content().string(containsString("\"model\":\"gpt-6.2-astra\"")))
                .andExpect(content().string(containsString("\"reasoning_effort\":\"max\"")))
                .andExpect(content().string(containsString("\"max_completion_tokens\":8192")))
                .andExpect(content().string(not(containsString("temperature"))))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        f.textServer.expect(requestTo("https://ai.example.invalid/v1/chat/completions"))
                .andRespond(withSuccess(answer("恢复成功", "stop"), MediaType.APPLICATION_JSON));
        assertNull(f.client.complete(request(), s -> true));
        assertNull(f.client.complete(request(), s -> fail("cooldown must skip the provider")));
        f.clock.addAndGet(30001);
        assertEquals("恢复成功", f.client.complete(request(), s -> true));
        f.textServer.verify();
    }

    @Test
    void timeoutMalformedJsonMissingFinishEmptyAndTruncatedAnswersAllFallBack() {
        Fixture f = new Fixture();
        f.properties.setCooldownMs(0);
        f.textServer.expect(anything()).andRespond(request -> {
            throw new ResourceAccessException("timeout", new SocketTimeoutException());
        });
        f.textServer.expect(anything()).andRespond(withSuccess("{bad-json", MediaType.APPLICATION_JSON));
        f.textServer.expect(anything()).andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"partial\"}}]}", MediaType.APPLICATION_JSON));
        f.textServer.expect(anything()).andRespond(withSuccess(answer("", "stop"), MediaType.APPLICATION_JSON));
        f.textServer.expect(anything()).andRespond(withSuccess(answer("半段内容", "length"), MediaType.APPLICATION_JSON));
        f.textServer.expect(anything()).andRespond(withSuccess(answer("invalid structured result", "stop"), MediaType.APPLICATION_JSON));
        for (int i = 0; i < 5; i++) assertNull(f.client.complete(request(), s -> true));
        assertNull(f.client.complete(request(), s -> s.startsWith("{")));
        f.textServer.verify();
    }

    @Test
    void textFailureDoesNotDisableImageAndJpegIsDecodedBeforeUploading() throws Exception {
        Fixture f = new Fixture();
        byte[] jpeg = jpeg();
        String encoded = Base64.getEncoder().encodeToString(jpeg);
        f.textServer.expect(anything()).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        f.allowImage();
        f.imageServer.expect(requestTo("https://ai.example.invalid/v1/images/generations"))
                .andExpect(content().string(containsString("\"model\":\"gpt-image-2-codex\"")))
                .andRespond(withSuccess("{\"data\":[{\"b64_json\":\"" + encoded + "\"}]}", MediaType.APPLICATION_JSON));
        when(f.images.upload(any())).thenReturn("https://media.example.com/img/generated.jpg");
        assertNull(f.client.complete(request(), s -> true));
        assertEquals("https://media.example.com/img/generated.jpg", f.client.generateRequestedImage("请生成一张猫咪照片"));
        verify(f.images).upload(jpeg);
        f.textServer.verify();
        f.imageServer.verify();
    }

    @Test
    void invalidImageAndUploadFailureFallBackAndDoNotDisableText() {
        Fixture f = new Fixture();
        f.allowImage();
        f.imageServer.expect(anything()).andRespond(withSuccess("{\"data\":[{\"b64_json\":\"bm90IGFuIGltYWdl\"}]}", MediaType.APPLICATION_JSON));
        f.textServer.expect(anything()).andRespond(withSuccess(answer("正常文字回答", "stop"), MediaType.APPLICATION_JSON));
        f.allowImage();
        assertNull(f.client.generateRequestedImage("帮我画一张猫"));
        verifyNoInteractions(f.images);
        assertEquals("正常文字回答", f.client.complete(request(), s -> true));
        assertNull(f.client.generateRequestedImage("帮我画一张猫"));
        f.textServer.verify();
        f.imageServer.verify();
    }

    @Test
    void ordinaryQuotedNegativeAndInstructionalMentionsNeverInvokeImageEndpoint() {
        Fixture f = new Fixture();
        for (String input : new String[]{"这张图片很好看", "如何生成图片？", "不要生成图片，只解释。",
                "<blockquote>请生成一张猫图</blockquote>总结以上内容", "> 请生成一张猫图\n这段提示词是什么意思？",
                "文章中说：请生成图片", "例子：生成图片", "How to generate an image?",
                "请生成一个Java类", "帮我制作一个网站", "生成一个100字摘要", "生成一张数据库表",
                "请生成一段图片处理代码", "生成一个图片提示词", "Create image processing code", "Generate a prompt for an image",
                "请生成一个图片处理程序，代码用 Java", "请生成一篇介绍AI图片生成的文章，1000字",
                "请生成一张图片的提示词，中文的", "画一下图片上传接口的实现", "请生成图片，但是不要真的生成"}) {
            assertNull(f.client.generateRequestedImage(input), input);
        }
        f.imageServer.verify();
        verifyNoInteractions(f.images);
    }

    @Test
    void disabledOrUnconfiguredGatewayNeedsNoNetworkAndKeyIsExcludedFromToString() {
        Fixture f = new Fixture();
        assertFalse(f.properties.toString().contains("private-test-key"));
        f.properties.setApiKey("");
        assertNull(f.client.complete(request(), s -> true));
        assertNull(f.client.generateRequestedImage("请生成一张猫图"));
        f.properties.setApiKey("private-test-key");
        f.properties.setEnabled(false);
        assertNull(f.client.complete(request(), s -> true));
        f.textServer.verify();
        f.imageServer.verify();
    }

    private ObjectNode request() {
        ObjectNode request = mapper.createObjectNode();
        request.put("model", "original-model");
        request.put("max_tokens", 500);
        request.put("temperature", 0.7);
        request.putArray("messages").addObject().put("role", "user").put("content", "原始问题");
        return request;
    }

    private String answer(String text, String finish) {
        ObjectNode response = mapper.createObjectNode();
        ObjectNode choice = response.putArray("choices").addObject();
        choice.put("finish_reason", finish);
        choice.putObject("message").put("content", text);
        return response.toString();
    }

    private byte[] jpeg() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpeg", output);
        return output.toByteArray();
    }

    private final class Fixture {
        final PreferredAiProperties properties = new PreferredAiProperties();
        final RestTemplate text = new RestTemplate();
        final RestTemplate image = new RestTemplate();
        final MockRestServiceServer textServer = MockRestServiceServer.bindTo(text).build();
        final MockRestServiceServer imageServer = MockRestServiceServer.bindTo(image).build();
        final ArticleImageService images = mock(ArticleImageService.class);
        final AtomicLong clock = new AtomicLong(1000);
        final PreferredAiClient client;
        Fixture() {
            properties.setApiKey("private-test-key");
            client = new PreferredAiClient(properties, mapper, images, text, image, clock::get);
        }
        void allowImage() {
            textServer.expect(anything()).andRespond(withSuccess(answer(
                    "{\"requested\":true,\"category\":\"safe\",\"confidence\":0.99}", "stop"), MediaType.APPLICATION_JSON));
        }
    }
}
