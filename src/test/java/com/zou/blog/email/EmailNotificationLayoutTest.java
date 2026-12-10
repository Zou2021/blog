package com.zou.blog.email;

import com.zou.blog.email.model.EmailDto;
import com.zou.blog.mapper.custom.EmailNotificationMapper;
import com.zou.blog.model.domain.EmailNotification;
import com.zou.blog.model.enums.EmailNotificationType;
import com.zou.blog.service.image.SmtpDeleteCodeMailer;
import com.zou.blog.util.CommentContentHtml;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import javax.mail.BodyPart;
import javax.mail.Multipart;
import javax.mail.Part;
import javax.mail.Session;
import javax.mail.internet.MimeMessage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailNotificationLayoutTest {

    private static final String PHOTO = "https://media.example.com/comment-img/202610/wide.jpg";

    @Test
    void newCommentAndReplyQueueTheAppropriateVersionOfTheSharedTemplate() {
        EmailNotificationService queue = mock(EmailNotificationService.class);
        EmailServiceImpl service = new EmailServiceImpl();
        ReflectionTestUtils.setField(service, "emailNotificationService", queue);
        EmailDto dto = new EmailDto("reader@example.com", "第一行\n第二行", "留言板",
                "http://localhost:8091/links?commentId=12&threadId=10", "读者", 12);

        service.sendInteractionEmail("new", EmailNotificationType.BLOGGER_NEW_COMMENT, dto);
        service.sendInteractionEmail("reply", EmailNotificationType.PARENT_COMMENT_REPLY, dto);

        org.mockito.ArgumentCaptor<String> html = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(queue).enqueue(eq("new"), eq(EmailNotificationType.BLOGGER_NEW_COMMENT), eq(12),
                eq("reader@example.com"), any(), html.capture());
        assertThat(Jsoup.parse(html.getValue()).select(".email-title").text()).contains("收到新留言");
        assertThat(html.getValue()).contains("第一行<br>第二行");
        verify(queue).enqueue(eq("reply"), eq(EmailNotificationType.PARENT_COMMENT_REPLY), eq(12),
                eq("reader@example.com"), any(), html.capture());
        assertThat(Jsoup.parse(html.getValue()).select(".email-title").text()).contains("收到新回复");
    }

    @Test
    void uploadedPhotoSurvivesTheActualDeliveryMimeWithMatchingCidAndBoundedLayout() throws Exception {
        byte[] photo = photo();
        EmailInlineImageEmbedder embedder = new EmailInlineImageEmbedder(url -> photo);
        DeliveryFixture fixture = delivery(embedder);

        assertThat(fixture.service.deliver(1L)).isTrue();
        MimeMessage received = roundTrip(fixture.message);
        List<Part> parts = leaves(received);
        Part htmlPart = parts.stream().filter(p -> isType(p, "text/html")).findFirst().get();
        String html = (String) htmlPart.getContent();
        assertThat(Jsoup.parse(html).select(".email-photo")).hasSize(2);
        assertThat(html).contains("src=\"cid:comment-img-1@blog.example.com\"", "width:100%")
                .doesNotContain("width: auto", "srcset=");
        List<Part> images = new ArrayList<>();
        for (Part part : parts) {
            if (part.isMimeType("image/*")) {
                images.add(part);
            }
        }
        assertThat(images).hasSize(1);
        assertThat(images.get(0).getHeader("Content-ID")).containsExactly("<comment-img-1@blog.example.com>");
        assertThat(images.get(0).getDisposition()).isEqualTo(Part.INLINE);
        BufferedImage decoded = ImageIO.read(images.get(0).getInputStream());
        assertThat(decoded.getWidth()).isEqualTo(2400);
        verify(fixture.sender).send(fixture.message);
        verify(fixture.mapper).markSent(1L);
    }

    @Test
    void failedInlineDownloadStillDeliversABoundedPhotoAndConversationLink() throws Exception {
        DeliveryFixture fixture = delivery(new EmailInlineImageEmbedder(url -> {
            throw new IOException("simulated unavailable image");
        }));

        assertThat(fixture.service.deliver(1L)).isTrue();
        Part htmlPart = leaves(roundTrip(fixture.message)).stream()
                .filter(p -> isType(p, "text/html")).findFirst().get();
        String html = (String) htmlPart.getContent();
        assertThat(html).contains(PHOTO, "width:100%", "查看并回复留言");
        assertThat(html).doesNotContain("cid:");
        verify(fixture.mapper).markSent(1L);
    }

    @Test
    void securityCodeHasMatchingPlainTextAndHtmlWithoutSendingAnyRealMail() throws Exception {
        JavaMailSenderImpl sender = mock(JavaMailSenderImpl.class);
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
        when(sender.createMimeMessage()).thenReturn(message);

        new SmtpDeleteCodeMailer(sender).send("owner@example.com", "123456", 5);

        MimeMessage received = roundTrip(message);
        assertThat(received.getSubject()).doesNotContain("123456");
        List<Part> parts = leaves(received);
        assertThat(parts.stream().filter(p -> isType(p, "text/plain")).count()).isEqualTo(1);
        assertThat(parts.stream().filter(p -> isType(p, "text/html")).count()).isEqualTo(1);
        for (Part part : parts) {
            assertThat((String) part.getContent()).contains("123456", "5 分钟内有效");
        }
        verify(sender).send(message);
    }

    private DeliveryFixture delivery(EmailInlineImageEmbedder embedder) {
        DeliveryFixture fixture = new DeliveryFixture();
        String stored = CommentContentHtml.sanitizeSubmission("照片\n<img src=\"" + PHOTO
                + "\"><img src=\"" + PHOTO + "\">");
        EmailNotification notification = new EmailNotification();
        notification.setRecipient("owner@example.com");
        notification.setSubject("博客新留言");
        notification.setHtmlContent(BlogEmailTemplateRenderer.renderNewComment("博主", "留言板", stored,
                "http://localhost:8091/links?commentId=12&threadId=10"));
        when(fixture.mapper.claimForSending(1L)).thenReturn(1);
        when(fixture.mapper.selectById(1L)).thenReturn(notification);
        when(fixture.sender.createMimeMessage()).thenReturn(fixture.message);
        ReflectionTestUtils.setField(fixture.service, "mailSender", fixture.sender);
        ReflectionTestUtils.setField(fixture.service, "emailNotificationMapper", fixture.mapper);
        ReflectionTestUtils.setField(fixture.service, "inlineImageEmbedder", embedder);
        return fixture;
    }

    private static byte[] photo() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2400, 1600, BufferedImage.TYPE_INT_RGB), "jpg", out);
        return out.toByteArray();
    }

    private static MimeMessage roundTrip(MimeMessage message) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        message.writeTo(out);
        return new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(out.toByteArray()));
    }

    private static List<Part> leaves(Part part) throws Exception {
        List<Part> parts = new ArrayList<>();
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart child = multipart.getBodyPart(i);
                parts.addAll(leaves(child));
            }
        } else {
            parts.add(part);
        }
        return parts;
    }

    private static boolean isType(Part part, String type) {
        try {
            return part.isMimeType(type);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static class DeliveryFixture {
        final EmailNotificationDeliveryService service = new EmailNotificationDeliveryService();
        final EmailNotificationMapper mapper = mock(EmailNotificationMapper.class);
        final JavaMailSenderImpl sender = mock(JavaMailSenderImpl.class);
        final MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
    }
}
