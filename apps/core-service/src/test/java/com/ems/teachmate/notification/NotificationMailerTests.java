package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.infrastructure.mail.SmtpNotificationMailer;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class NotificationMailerTests {
  @Test
  void emailContainsOnlyFixedTemplateAndOwnedNotificationLink() {
    JavaMailSender sender = mock(JavaMailSender.class);
    SmtpNotificationMailer mailer =
        new SmtpNotificationMailer(
            sender, "no-reply@example.invalid", "https://student.example.invalid");
    UUID id = UUID.randomUUID();
    mailer.send("test@example.invalid", id);
    ArgumentCaptor<SimpleMailMessage> capture = ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(sender).send(capture.capture());
    SimpleMailMessage message = capture.getValue();
    assertThat(message.getSubject()).isEqualTo(Notice.TITLE);
    assertThat(message.getText())
        .isEqualTo(
            Notice.BODY
                + "\n\nĐăng nhập để xem thông báo: https://student.example.invalid/notifications/"
                + id);
    assertThat(message.getTo()).containsExactly("test@example.invalid");
    assertThat(message.getText()).doesNotContain("test@example.invalid");
  }
}
