package com.zou.blog.task;

import com.zou.blog.email.EmailNotificationService;
import com.zou.blog.model.enums.EmailNotificationType;
import com.zou.blog.service.miniapp.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.util.Collections;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MiniappFeedbackMailTaskTest {
    @Test void recoveredFeedbackUsesOneMailKeyAndAcknowledgesOnlyAfterEnqueue() {
        MiniappAdminProperties config = new MiniappAdminProperties();
        config.setToken("test");
        RecipeAdminClient client = mock(RecipeAdminClient.class);
        EmailNotificationService mail = mock(EmailNotificationService.class);
        MiniappFeedback item = new MiniappFeedback();
        item.setId(47L);
        item.setContent("少放一点盐\n<img src=x> & 谢谢");
        when(client.pendingFeedbackMail()).thenReturn(Collections.singletonList(item));
        doThrow(new IllegalStateException("模拟队列不可用")).doNothing().when(mail)
                .enqueue(anyString(), any(), isNull(), anyString(), anyString(), anyString());
        MiniappFeedbackMailTask task = new MiniappFeedbackMailTask(config, client, mail);
        task.collect();
        verify(client, never()).acknowledgeFeedbackMail(anyLong());
        task.collect();
        verify(client).acknowledgeFeedbackMail(47L);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(mail, times(2)).enqueue(eq("miniapp:feedback:47"), eq(EmailNotificationType.MINIAPP_NEW_FEEDBACK),
                isNull(), eq("owner@example.invalid"), eq("炊想 · 新反馈 #47"), body.capture());
        Document email = Jsoup.parse(body.getValue());
        assertTrue(email.select("img").isEmpty());
        assertEquals("少放一点盐 <img src=x> & 谢谢", email.select("blockquote").text());
        assertEquals("http://localhost:8091/admin/miniapp/feedback?feedbackId=47", email.select("a").attr("href"));
    }
}
