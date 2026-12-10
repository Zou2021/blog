package com.zou.blog.email;

import com.zou.blog.email.model.EmailDto;
import com.zou.blog.model.enums.EmailNotificationType;

public interface EmailService {

    void sendInteractionEmail(String idempotencyKey,
                              EmailNotificationType type,
                              EmailDto email);

    void sendHtmlEmail(String idempotencyKey,
                       EmailNotificationType type,
                       Integer commentId,
                       String recipient,
                       String subject,
                       String htmlContent);
}
