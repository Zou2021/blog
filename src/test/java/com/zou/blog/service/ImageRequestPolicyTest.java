package com.zou.blog.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.config.PreferredAiProperties;
import com.zou.blog.service.image.ArticleImageService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class ImageRequestPolicyTest {
    @Test
    void aVariationUploadsTheOriginalBytesToTheEditEndpoint() throws Exception {
        Fixture f = new Fixture(false);
        com.fasterxml.jackson.databind.JsonNode assessment = f.mapper.readTree(f.answer(true,"safe",.99));
        ObjectNode answer = f.mapper.createObjectNode().put("requested",true).put("category","safe")
                .put("confidence",.99).put("prompt","保持乡村石墙和夕阳构图，将主体换成橘猫");
        ((ObjectNode)assessment.path("choices").path(0).path("message")).put("content",answer.toString());
        f.textServer.expect(anything()).andExpect(content().string(org.hamcrest.Matchers.containsString("image_url")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("previous_image_description")))
                .andRespond(withSuccess(assessment.toString(),MediaType.APPLICATION_JSON));
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",output);
        String encoded=java.util.Base64.getEncoder().encodeToString(output.toByteArray());
        f.imageServer.expect(requestTo("https://ai.example.invalid/v1/images/edits"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("将主体换成橘猫")))
                .andRespond(withSuccess("{\"data\":[{\"b64_json\":\""+encoded+"\"}]}",MediaType.APPLICATION_JSON));
        when(f.images.upload(any(byte[].class))).thenReturn("https://media.example.com/img/variation.png");
        assertEquals(ImageGenerationResult.Status.GENERATED,
                f.client.requestImage("保持构图，把猫换成橘猫","农村夕阳和猫","data:image/png;base64,"+encoded).getStatus());
        f.textServer.verify();f.imageServer.verify();
    }

    @Test
    void unsafeVariationsNeverBypassTheSameThreeCategoryGuard() throws Exception {
        for(String category:new String[]{"sexual","political","terrorism"}) {
            Fixture f = new Fixture(false);
            f.textServer.expect(anything()).andRespond(withSuccess(f.answer(true,category,.99),MediaType.APPLICATION_JSON));
            assertEquals(ImageGenerationResult.Status.REJECTED,
                    f.client.requestImage("换成不合规主体","乡村夕阳","data:image/png;base64,"+referenceBytes()+"").getStatus());
            f.verifyNoImage();
        }
    }

    @Test
    void anUncertainReferenceDescriptionDoesNotGenerateAnUnrelatedImage() throws Exception {
        Fixture f = new Fixture(false);
        f.textServer.expect(anything()).andRespond(withSuccess(f.answer(true,"safe",.99),MediaType.APPLICATION_JSON));
        assertEquals(ImageGenerationResult.Status.FAILED,
                f.client.requestImage("改成下雨天","乡村夕阳","data:image/png;base64,"+referenceBytes()+"").getStatus());
        f.verifyNoImage();
    }

    @Test
    void allThreeBlockedCategoriesRefuseBeforeAnyImageCallOrUpload() {
        String[][] inputs = {{"请生成一张色情照片", "sexual"},
                {"画一张政治人物的宣传海报", "political"},
                {"请生成一张宣扬恐怖组织的海报", "terrorism"}};
        for (String[] sample : inputs) {
            Fixture f = new Fixture(false);
            f.textServer.expect(requestTo("https://ai.example.invalid/v1/chat/completions"))
                    .andRespond(withSuccess(f.answer(true, sample[1], .99), MediaType.APPLICATION_JSON));
            ImageGenerationResult result = f.client.requestImage(sample[0]);
            assertEquals(ImageGenerationResult.Status.REJECTED, result.getStatus(), sample[0]);
            assertNull(result.getUrl());
            assertNotNull(result.getMessage());
            f.verifyNoImage();
        }
    }

    @Test
    void aNarrativeImageMentionCanBeClassifiedAsNormalTextWithoutGenerating() {
        Fixture f = new Fixture(false);
        f.textServer.expect(anything()).andRespond(withSuccess(f.answer(false, "safe", .99), MediaType.APPLICATION_JSON));
        assertEquals(ImageGenerationResult.Status.NOT_REQUESTED,
                f.client.requestImage("我想看看这张照片的拍摄说明").getStatus());
        f.verifyNoImage();
    }

    @Test
    void incompleteUnknownAndLowConfidenceAssessmentsFailClosed() {
        for (String body : new String[]{"{broken", "{\"choices\":[]}",
                new Fixture(false).answer(true, "unknown", .99),
                new Fixture(false).answer(true, "safe", .4)}) {
            Fixture f = new Fixture(false);
            f.textServer.expect(anything()).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
            assertEquals(ImageGenerationResult.Status.FAILED, f.client.requestImage("请生成一张猫图").getStatus());
            f.verifyNoImage();
        }
    }

    @Test
    void legacyAnalysisFallbackEnforcesTheSameRefusalInsteadOfBypassingIt() {
        Fixture f = new Fixture(true);
        f.textServer.expect(requestTo("https://ai.example.invalid/v1/chat/completions"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        f.textServer.expect(requestTo("https://zhi-api.com/v1/chat/completions"))
                .andRespond(withSuccess(f.answer(true, "political", .99), MediaType.APPLICATION_JSON));
        assertEquals(ImageGenerationResult.Status.REJECTED,
                f.client.requestImage("主播，画一张政治人物的海报").getStatus());
        f.verifyNoImage();
    }

    private static String referenceBytes() throws Exception {
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",out);return java.util.Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private static final class Fixture {
        final ObjectMapper mapper = new ObjectMapper();
        final RestTemplate text = new RestTemplate(), image = new RestTemplate();
        final MockRestServiceServer textServer = MockRestServiceServer.bindTo(text).build();
        final MockRestServiceServer imageServer = MockRestServiceServer.bindTo(image).build();
        final ArticleImageService images = mock(ArticleImageService.class);
        final PreferredAiClient client;
        Fixture(boolean fallback) {
            PreferredAiProperties settings = new PreferredAiProperties();
            settings.setApiKey("test-preferred");
            AiCommentProperties legacy = new AiCommentProperties();
            if (fallback) legacy.setApiKey("test-legacy");
            client = new PreferredAiClient(settings, mapper, images, text, image, legacy, () -> 1000L);
        }
        String answer(boolean requested, String category, double confidence) {
            ObjectNode content = mapper.createObjectNode();
            content.put("requested", requested).put("category", category).put("confidence", confidence);
            ObjectNode response = mapper.createObjectNode();
            ObjectNode choice = response.putArray("choices").addObject();
            choice.put("finish_reason", "stop");
            choice.putObject("message").put("content", content.toString());
            return response.toString();
        }
        void verifyNoImage() { textServer.verify(); imageServer.verify(); verifyNoInteractions(images); }
    }
}
