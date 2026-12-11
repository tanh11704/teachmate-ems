package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.infrastructure.mail.SmtpNotificationMailer;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class NotificationMailerTests {
  @Test
  void lockEmailContainsOnlyApprovedTextAndVietnamDeadline() {
    JavaMailSender sender = mock(JavaMailSender.class);
    SmtpNotificationMailer mailer =
        new SmtpNotificationMailer(
            sender, "no-reply@example.invalid", "https://student.example.invalid");
    mailer.sendModerationLock("target@example.invalid", Instant.parse("2026-12-19T19:45:00Z"));
    ArgumentCaptor<SimpleMailMessage> capture = ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(sender).send(capture.capture());
    assertThat(capture.getValue().getTo()).containsExactly("target@example.invalid");
    assertThat(capture.getValue().getText())
        .isEqualTo(
            "Tài khoản TeachMate của bạn đã bị tạm khóa do vi phạm quy định cộng đồng. "
                + "Nếu bạn cho rằng đây là nhầm lẫn, hãy liên hệ kênh hỗ trợ trong vòng 14 ngày."
                + "\n\nHạn khiếu nại: 20/12/2026 02:45 (Asia/Ho_Chi_Minh)");
  }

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
