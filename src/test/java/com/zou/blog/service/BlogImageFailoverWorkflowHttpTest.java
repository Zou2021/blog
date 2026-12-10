package com.zou.blog.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.zou.blog.config.AiCommentProperties;
import com.zou.blog.config.PreferredAiProperties;
import com.zou.blog.config.QiniuCoverProperties;
import com.zou.blog.email.EmailService;
import com.zou.blog.mapper.custom.CommentsMapper;
import com.zou.blog.mapper.generator.ArticleMapper;
import com.zou.blog.model.domain.Article;
import com.zou.blog.model.domain.ArticleCustom;
import com.zou.blog.model.domain.Comments;
import com.zou.blog.model.dto.AiReplyResult;
import com.zou.blog.model.enums.CommentAuditStatus;
import com.zou.blog.service.image.ArticleImageService;
import com.zou.blog.service.image.ImageObjectStore;
import com.zou.blog.service.impl.AiChatServiceImpl;
import com.zou.blog.service.impl.AiCommentServiceImpl;
import com.zou.blog.util.CommentAuditStatusCodec;
import com.zou.blog.util.CommentContentHtml;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real loopback HTTP covers the provider chain; object store, database and mail are local test doubles. */
@Timeout(12)
class BlogImageFailoverWorkflowHttpTest {
    private static final String SOL = "/ai.example.invalid/v1/chat/completions";
    private static final String LUNA = "/zhi-api.com/v1/chat/completions";
    private static final String EDIT = "/ai.example.invalid/v1/images/edits";
    private static final String IMAGE = "/ai.example.invalid/v1/images/generations";
    private static final String ARTICLE = "/api.chatanywhere.tech/v1/chat/completions";

    @Test void solUnavailableThenLunaAllowsAndTheRealServiceStoresTheValidatedImageReplyBeforeNotifications() throws Exception {
        try (Fixture f = new Fixture()) {
            f.auditAndPolicy("safe"); f.successfulImage();
            assertTrue(f.service.processComment(7));
            ArgumentCaptor<Comments> saved = ArgumentCaptor.forClass(Comments.class);
            verify(f.comments).completeAiReply(eq(7), saved.capture());
            String html = CommentContentHtml.normalizeStoredHtml(saved.getValue().getContent());
            assertTrue(html.contains(f.storedUrl.get()), html);
            assertTrue(html.contains("以上回复由AI自动生成"), html);
            assertFalse(saved.getValue().getContent().contains("base64"));
            org.mockito.InOrder order = inOrder(f.storage, f.objects, f.comments, f.mail);
            order.verify(f.storage).upload(any(byte[].class));
            order.verify(f.objects).put(eq("test-bucket"), matches("img/fallback/[0-9a-f-]+\\.jpg"), any(byte[].class), eq("image/jpeg"));
            order.verify(f.comments).completeAiReply(eq(7), any(Comments.class));
            order.verify(f.mail).sendInteractionEmail(anyString(), any(), any());
            order.verify(f.mail).sendHtmlEmail(anyString(), any(), eq(7), eq("reader@example.com"), anyString(), anyString());
            f.assertRouteModels(SOL, "gpt-6.2-astra", 2);
            f.assertRouteModels(LUNA, "gpt-6-luna", 2);
            f.assertRouteModels(IMAGE, "gpt-image-2-codex", 1);
            assertArrayEquals(f.imageBytes, f.uploadedBytes());
            f.verify();
        }
    }

    @Test void mandatoryReplyExplainsPolicyRefusalWithoutGeneratingAnImage() throws Exception {
        for (String category : new String[]{"sexual", "political", "terrorism"}) {
            try (Fixture f = new Fixture()) {
                f.auditAndPolicy(category);
                assertTrue(f.service.processComment(7));
                ArgumentCaptor<Comments> refusal=ArgumentCaptor.forClass(Comments.class);
                verify(f.comments).completeAiReply(eq(7),refusal.capture());assertTrue(refusal.getValue().getContent().contains("不予生成"));
                verifyNoInteractions(f.storage);
                assertEquals(0, f.count(IMAGE));
                f.verify();
            }
        }
    }

    @Test void unavailableFallbackPolicyLeavesARetryableFailureAndNeverGenerates() throws Exception {
        for (String body : new String[]{null, "{broken"}) {
            try (Fixture f = new Fixture()) {
                f.auditThenSolPolicyFailure(); f.enqueue(LUNA, body == null ? 503 : 200, body == null ? "{}" : f.response(body));
                assertTrue(f.service.processComment(7));
                verify(f.comments).transitionAuditStatus(eq(7), eq(CommentAuditStatus.AI_REPLY_FAILED), contains("图片需求分析"), eq(CommentAuditStatus.AI_REPLYING));
                verify(f.comments, never()).completeAiReply(anyInt(), any());
                verifyNoInteractions(f.storage);
                verify(f.mail, never()).sendInteractionEmail(anyString(), any(), any());
                assertEquals(0, f.count(IMAGE)); f.verify();
            }
        }
    }

    @Test void validButUncertainImageIntentPublishesAClarificationWithoutGenerating() throws Exception {
        try (Fixture f = new Fixture()) {
            f.auditThenSolPolicyFailure();
            f.enqueue(LUNA, 200, f.response(
                    "{\"requested\":true,\"action\":\"generate\",\"category\":\"safe\",\"confidence\":0.4}"));
            assertTrue(f.service.processComment(7));
            ArgumentCaptor<Comments> saved = ArgumentCaptor.forClass(Comments.class);
            verify(f.comments).completeAiReply(eq(7), saved.capture());
            assertTrue(saved.getValue().getContent().contains("请描述要生成的图片内容"));
            verifyNoInteractions(f.storage);
            assertEquals(0, f.count(IMAGE));
            f.verify();
        }
    }

    @Test void referenceImageAndLunaReconstructedPromptSurviveThePolicyFallbackAndReachTheSavedReply() throws Exception {
        try (Fixture f = new Fixture()) {
            Comments original = new Comments(); original.setId(10); original.setBlogId(1); original.setParentId(-1);
            original.setContent("生成一张农村夕阳和猫的照片"); original.setIsVisible(1); original.setIp("guest:127.0.0.1");
            Comments prior = new Comments(); prior.setId(9); prior.setBlogId(1); prior.setParentId(10); prior.setIsVisible(1); prior.setIp("ai:127.0.0.1||3");
            prior.setContent("已按描述生成：<img src=\"https://media.example.com/img/prior-cat.jpg\" alt=\"AI生成的图片\">");
            when(f.commentMapper.selectById(9)).thenReturn(prior); when(f.commentMapper.selectById(10)).thenReturn(original);
            f.comment.setParentId(9); f.comment.setContent("保持构图，把猫换成白猫");
            f.auditThenSolPolicyFailure();
            String edit = "{\"requested\":true,\"action\":\"edit\",\"edit_scope\":\"local\",\"preserve\":[],\"changes\":[\"将猫改为白色\"],\"category\":\"safe\",\"confidence\":0.99,\"prompt\":\"农村夕阳石墙构图中的一只白猫\"}";
            f.enqueue(LUNA, 200, f.response(edit));
            f.enqueue(SOL, 503, "{}");
            f.enqueue(LUNA, 200, f.response(edit));
            f.enqueue(EDIT,200,"{\"data\":[{\"b64_json\":\""+Base64.getEncoder().encodeToString(f.imageBytes)+"\"}]}");
            assertTrue(f.service.processComment(7));
            List<Call> policy = new ArrayList<>(); for (Call call : f.calls) if (call.path.equals(LUNA)) policy.add(call);
            assertEquals(3, policy.size());
            assertFalse(policy.get(1).body.contains(f.imageData));
            assertTrue(policy.get(2).body.contains(f.imageData), policy.get(2).body);
            assertTrue(policy.get(1).body.contains("previous_image_description"), policy.get(1).body);
            assertTrue(policy.get(1).body.contains("农村夕阳"), policy.get(1).body);
            for (Call call : f.calls) if (call.path.equals(EDIT)) { assertTrue(call.body.contains("农村夕阳石墙构图中的一只白猫")); assertTrue(call.body.contains("name=\"image[]\"")); }
            ArgumentCaptor<Comments> saved = ArgumentCaptor.forClass(Comments.class);
            verify(f.comments).completeAiReply(eq(7), saved.capture());
            assertTrue(saved.getValue().getContent().contains(f.storedUrl.get()));
            f.verify();
        }
    }

    @Test void failedImageGenerationCanRetryThroughFallbackPolicyAndSaveExactlyOneImageReply() throws Exception {
        try (Fixture f = new Fixture()) {
            f.auditAndPolicy("safe"); f.enqueue(IMAGE, 502, "{}");
            assertTrue(f.service.processComment(7));
            verify(f.comments).transitionAuditStatus(eq(7), eq(CommentAuditStatus.AI_REPLY_FAILED), contains("图片没有生成成功"), eq(CommentAuditStatus.AI_REPLYING));
            verify(f.comments, never()).completeAiReply(anyInt(), any()); verifyNoInteractions(f.storage);
            f.comment.setIp(CommentAuditStatusCodec.encode("guest:127.0.0.1", CommentAuditStatus.AI_REPLY_FAILED, "provider outage"));
            f.comment.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(CommentAuditStatus.AI_REPLY_FAILED));
            f.clock.addAndGet(31000);
            f.policyFallback("safe"); f.successfulImage();
            assertTrue(f.service.reprocessFailedComment(7));
            verify(f.comments, times(1)).completeAiReply(eq(7), any());
            verify(f.storage, times(1)).upload(any(byte[].class));
            f.assertRouteModels(IMAGE, "gpt-image-2-codex", 2); f.verify();
        }
    }

    @Test void imageStorageFailureDoesNotPublishAnImageOrConvertItIntoATextReply() throws Exception {
        try (Fixture f = new Fixture()) {
            f.auditAndPolicy("safe"); f.successfulImage();
            doThrow(new IllegalStateException("offline storage failure")).when(f.objects).put(anyString(), anyString(), any(byte[].class), anyString());
            assertTrue(f.service.processComment(7));
            verify(f.comments).transitionAuditStatus(eq(7), eq(CommentAuditStatus.AI_REPLY_FAILED), contains("图片没有生成成功"), eq(CommentAuditStatus.AI_REPLYING));
            verify(f.comments, never()).completeAiReply(anyInt(), any());
            verify(f.mail, never()).sendInteractionEmail(anyString(), any(), any());
            f.assertRouteModels(LUNA, "gpt-6-luna", 2); f.verify();
        }
    }

    @Test void commentImageAuditFallbackRetainsTheSameValidatedImagePayload() throws Exception {
        try (Fixture f = new Fixture()) {
            f.comment.setContent("这张截图的内容是否正常？<img src=\"https://media.example.com/comment-img/input.png\">");
            f.enqueue(SOL, 503, "{}"); f.enqueue(LUNA, 200, f.response("{\"approved\":true,\"confidence\":0.99,\"reason\":\"正常图片\"}"));
            assertTrue(f.service.auditComment(f.comment).isApproved());
            f.assertImagePayloadRetained(SOL, LUNA); assertEquals(0, f.count(IMAGE)); f.verify();
        }
    }

    @Test void commentImageReplyFallbackRetainsTheImageAndItsCurrentAuthorLabel() throws Exception {
        try (Fixture f = new Fixture()) {
            f.comment.setContent("这张截图里为什么请求超时？<img src=\"https://media.example.com/comment-img/input.png\">");
            f.enqueue(SOL,200,f.response("{\"requested\":false,\"action\":\"none\",\"category\":\"safe\",\"confidence\":0.99}"));
            f.enqueue(SOL, 503, "{}");
            f.enqueue(LUNA, 200, f.response("{\"reply\":\"截图里的超时表示当前等待达到截止时间，不意味着后台任务已经停止。\",\"emojis\":[]}"));
            AiReplyResult result = f.service.generateReply(f.comment, "请求超时", "超时只结束等待。");
            assertTrue(result.isSuccess(), result.getErrorMessage()); assertEquals("gpt-6-luna", result.getModel());
            assertEquals(3, f.calls.size());
            assertFalse(f.calls.get(0).body.contains(f.imageData));
            assertTrue(f.calls.get(1).body.contains(f.imageData));
            assertTrue(f.calls.get(2).body.contains(f.imageData));
            for (Call call : f.calls) if(!call.body.contains("current_user_text")) assertTrue(call.body.contains("current-commenter"), call.body);
            assertEquals(0, f.count(IMAGE)); f.verify();
        }
    }

    @Test void articleTextFallbackPreservesMarkdownImageReferenceAndCaptionWithoutPretendingToBeVision() throws Exception {
        try (Fixture f = new Fixture()) {
            f.enqueue(SOL, 503, "{}");
            f.enqueue(LUNA,200,f.response("{\"requested\":false,\"action\":\"none\",\"category\":\"safe\",\"confidence\":0.99}"));
            f.enqueue(SOL, 503, "{}");
            f.enqueue(ARTICLE, 200, f.response("图注中的边界说明了各层之间的职责划分。"));
            assertEquals("图注中的边界说明了各层之间的职责划分。", f.articleService().chat(1, "文中的架构图为什么这样分层？", Collections.emptyList()));
            for (Call call : f.calls) {
                if (call.body.contains("current_user_text")) continue;
                assertTrue(call.body.contains("https://media.example.com/img/architecture.png"), call.body);
                assertTrue(call.body.contains("分层架构图"), call.body);
                assertFalse(call.body.contains("\"image_url\""), call.body);
            }
            f.verify();
        }
    }

    private static final class Call {
        final String path, body, authorization, method;
        Call(String path, String body, String authorization, String method) {
            this.path = path; this.body = body; this.authorization = authorization; this.method = method;
        }
    }
    private static final class Reply {
        final int status; final String body;
        Reply(int status, String body) { this.status = status; this.body = body; }
    }
    private static final class Fixture implements AutoCloseable {
        final ObjectMapper mapper = new ObjectMapper();
        final HttpServer server;
        final ExecutorService workers = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });
        final Map<String, Queue<Reply>> replies = new ConcurrentHashMap<>();
        final List<Call> calls = new CopyOnWriteArrayList<>();
        final List<String> unexpected = new CopyOnWriteArrayList<>();
        final AtomicLong clock = new AtomicLong(1000);
        final QiniuCoverProperties media = new QiniuCoverProperties();
        final ImageObjectStore objects = mock(ImageObjectStore.class);
        final ArticleImageService storage = spy(new ArticleImageService(media, objects));
        final AtomicReference<String> storedUrl = new AtomicReference<>();
        final CommentsMapper commentMapper = mock(CommentsMapper.class);
        final ArticleMapper articles = mock(ArticleMapper.class);
        final EmailService mail = mock(EmailService.class);
        final CommentService comments = mock(CommentService.class, call -> "transitionAuditStatus".equals(call.getMethod().getName())
                ? true : org.mockito.Answers.RETURNS_DEFAULTS.answer(call));
        final Comments comment = new Comments();
        final AiCommentProperties settings = new AiCommentProperties();
        final AiCommentServiceImpl service = new AiCommentServiceImpl();
        final RestTemplate preferredRest, imageRest, legacyRest;
        final PreferredAiClient preferred;
        final byte[] imageBytes;
        final String imageData;

        Fixture() throws Exception {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); server.setExecutor(workers);
            server.createContext("/", this::respond); server.start();
            SimpleClientHttpRequestFactory physical = new SimpleClientHttpRequestFactory();
            physical.setConnectTimeout(1000); physical.setReadTimeout(3000);
            ClientHttpRequestFactory localOnly = (uri, method) -> {
                if (!Arrays.asList("ai.example.invalid", "zhi-api.com", "api.chatanywhere.tech").contains(uri.getHost()))
                    throw new IOException("Unexpected test target");
                return physical.createRequest(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/" + uri.getHost() + uri.getRawPath()), method);
            };
            preferredRest = new RestTemplate(localOnly); imageRest = new RestTemplate(localOnly); legacyRest = new RestTemplate(localOnly);
            settings.setApiKey("test-luna"); settings.setMaxRetries(1); settings.setRetryInterval(0); settings.setEnableLocalFilter(false);
            PreferredAiProperties primary = new PreferredAiProperties(); primary.setApiKey("test-sol");
            preferred = new PreferredAiClient(primary, mapper, storage, preferredRest, imageRest, settings, clock::get);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpeg", bytes); imageBytes = bytes.toByteArray();
            imageData = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(imageBytes);
            comment.setId(7); comment.setBlogId(1); comment.setParentId(-1); comment.setNickname("读者"); comment.setEmail("reader@example.com");
            comment.setContent("主播主播，可以生成一张农村、夕阳和猫的照片吗？");
            comment.setIp(CommentAuditStatusCodec.encode("guest:127.0.0.1", CommentAuditStatus.PENDING, null));
            comment.setIsVisible(CommentAuditStatusCodec.visibilityForStorage(CommentAuditStatus.PENDING));
            when(commentMapper.selectById(7)).thenReturn(comment);
            Article article = new Article(); article.setId(1); article.setArticleTitle("本地验收"); article.setArticleUrl("links");
            when(articles.selectById(1)).thenReturn(article); when(comments.findThreadId(anyInt())).thenReturn(7);
            when(comments.completeAiReply(eq(7), any())).thenAnswer(call -> { ((Comments) call.getArgument(1)).setId(8); return true; });
            media.getImage().setBucket("test-bucket"); media.getImage().setPrefix("img/fallback/");
            doAnswer(call -> { storedUrl.set(media.getImage().getDomain() + "/" + call.getArgument(1)); return null; })
                    .when(objects).put(anyString(), anyString(), any(byte[].class), anyString());
            EmojiService emojis = mock(EmojiService.class); when(emojis.getAvailableEmojiNames()).thenReturn(Collections.emptySet());
            CommentImageDataUrlResolver resolver = mock(CommentImageDataUrlResolver.class);
            when(resolver.resolveAll(anyList())).thenReturn(Collections.singletonList(imageData));
            when(resolver.resolveOriginalAll(anyList())).thenReturn(Collections.singletonList(imageData));
            for (Object[] pair : new Object[][]{{"aiCommentProperties", settings}, {"preferredAiClient", preferred}, {"objectMapper", mapper},
                    {"restTemplate", legacyRest}, {"imageRestTemplate", legacyRest}, {"commentsMapper", commentMapper}, {"articleMapper", articles},
                    {"commentService", comments}, {"emailService", mail}, {"emojiService", emojis}, {"commentImageDataUrlResolver", resolver}})
                ReflectionTestUtils.setField(service, (String) pair[0], pair[1]);
        }

        void enqueue(String path, int status, String body) { replies.computeIfAbsent(path, ignored -> new ConcurrentLinkedQueue<>()).add(new Reply(status, body)); }
        String response(String content) { ObjectNode root = mapper.createObjectNode(); ObjectNode choice = root.putArray("choices").addObject(); choice.put("finish_reason", "stop"); choice.putObject("message").put("content", content); return root.toString(); }
        void auditThenSolPolicyFailure() { enqueue(SOL, 503, "{}"); enqueue(LUNA, 200, response("{\"approved\":true,\"confidence\":0.99,\"reason\":\"正常请求\"}")); enqueue(SOL, 503, "{}"); }
        void auditAndPolicy(String category) { auditThenSolPolicyFailure(); enqueue(LUNA, 200, response("{\"requested\":true,\"action\":\"generate\",\"category\":\"" + category + "\",\"confidence\":0.99,\"prompt\":\"按留言要求生成图片\"}")); }
        void policyFallback(String category) { enqueue(SOL, 503, "{}"); enqueue(LUNA, 200, response("{\"requested\":true,\"action\":\"generate\",\"category\":\"" + category + "\",\"confidence\":0.99,\"prompt\":\"按留言要求生成图片\"}")); }
        void successfulImage() { enqueue(IMAGE, 200, "{\"data\":[{\"b64_json\":\"" + Base64.getEncoder().encodeToString(imageBytes) + "\"}]}"); }
        long count(String path) { return calls.stream().filter(c -> c.path.equals(path)).count(); }
        void assertRouteModels(String path, String model, int count) throws Exception {
            assertEquals(count, count(path));
            for (Call call : calls) if (call.path.equals(path)) {
                assertEquals(model, mapper.readTree(call.body).path("model").asText());
                assertEquals("Bearer " + (LUNA.equals(path) ? "test-luna" : ARTICLE.equals(path) ? "test-article" : "test-sol"), call.authorization);
            }
        }
        void assertImagePayloadRetained(String first,String second){assertImagePayloadRetained(first,second,1);}
        void assertImagePayloadRetained(String first,String second,int firstCalls){assertEquals(firstCalls+1,calls.size());for(int i=0;i<firstCalls;i++)assertEquals(first,calls.get(i).path);assertEquals(second,calls.get(firstCalls).path);for(Call call:calls){assertTrue(call.body.contains(imageData),call.body);assertTrue(call.body.contains("\"image_url\""),call.body);}}

        byte[] uploadedBytes() { ArgumentCaptor<byte[]> bytes = ArgumentCaptor.forClass(byte[].class); org.mockito.Mockito.verify(storage).upload(bytes.capture()); return bytes.getValue(); }
        void verify() {
            assertTrue(unexpected.isEmpty(), unexpected.toString());
            replies.forEach((path, queue) -> assertTrue(queue.isEmpty(), "Unused response at " + path));
            calls.forEach(call -> {
                assertEquals("POST", call.method);
                assertEquals("Bearer " + (LUNA.equals(call.path) ? "test-luna" : ARTICLE.equals(call.path) ? "test-article" : "test-sol"), call.authorization);
            });
        }
        void respond(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(); InputStream input = exchange.getRequestBody(); byte[] block = new byte[1024]; int n;
            while ((n = input.read(block)) != -1) bytes.write(block, 0, n);
            calls.add(new Call(path, new String(bytes.toByteArray(), StandardCharsets.UTF_8),
                    exchange.getRequestHeaders().getFirst("Authorization"), exchange.getRequestMethod()));
            Queue<Reply> queue = replies.get(path); Reply reply = queue == null ? null : queue.poll();
            if (reply == null) { unexpected.add(path); reply = new Reply(500, "{}"); }
            byte[] body = reply.body.getBytes(StandardCharsets.UTF_8); exchange.getResponseHeaders().set("Content-Type", "application/json;charset=UTF-8");
            exchange.sendResponseHeaders(reply.status, body.length); try (java.io.OutputStream out = exchange.getResponseBody()) { out.write(body); }
        }
        AiChatServiceImpl articleService() {
            ArticleCustom article = new ArticleCustom(); article.setId(1); article.setArticleStatus(0); article.setArticleTitle("图文说明");
            article.setArticleContentMd("完整正文。\n![分层架构图](https://media.example.com/img/architecture.png)\n图注说明层次边界。");
            ArticleService articles = mock(ArticleService.class); when(articles.findByArticleId(1)).thenReturn(article);
            ArticleAiContextService context = new ArticleAiContextService(); ReflectionTestUtils.setField(context, "articleService", articles); ReflectionTestUtils.setField(context, "articleContextFormatter", new ArticleContextFormatter());
            AiChatServiceImpl chat = new AiChatServiceImpl();
            for (Object[] pair : new Object[][]{{"enabled", true}, {"preferredAiClient", preferred}, {"objectMapper", mapper}, {"restTemplate", legacyRest},
                    {"articleAiContextService", context}, {"apiKey", "test-article"}, {"fallbackApiKey", "test-article-secondary"},
                    {"apiUrl", "https://api.chatanywhere.tech/v1/chat/completions"}, {"model", "deepseek-v4-flash"}, {"maxTokens", 4096}, {"temperature", 0.7}})
                ReflectionTestUtils.setField(chat, (String) pair[0], pair[1]);
            return chat;
        }
        @Override public void close() { server.stop(0); workers.shutdownNow(); }
    }
}
