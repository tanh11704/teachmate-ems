package com.ems.teachmate.guardian.infrastructure.mail;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.time.Instant;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

class GuardianLinkMailerTest {
  @Test
  void disabledMailNeverDelivers() {
    assertThat(
            new DisabledGuardianInvitationMailer()
                .send(
                    "parent@example.test", null, "{{EMAIL_URL}}", "{{EMAIL_CODE}}", Instant.now()))
        .isFalse();
  }

  @Test
  void smtpSendsOnlyToParentAndFailureIsClosed() throws Exception {
    JavaMailSender sender = mock(JavaMailSender.class);
    MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
    when(sender.createMimeMessage()).thenReturn(message);
    SmtpGuardianInvitationMailer mailer = new SmtpGuardianInvitationMailer(sender);
    ReflectionTestUtils.setField(mailer, "from", "no-reply@example.test");
    assertThat(
            mailer.send(
                "parent@example.test",
                "Tên học sinh",
                "https://parent.example.test/guardian-links/accept?token={{EMAIL_TOKEN}}",
                "{{EMAIL_CODE}}",
                Instant.parse("2026-11-05T00:00:00Z")))
        .isTrue();
    assertThat(message.getAllRecipients()[0].toString()).isEqualTo("parent@example.test");
    assertThat(message.getContent().toString())
        .contains("{{EMAIL_CODE}}", "{{EMAIL_TOKEN}}", "Tên học sinh");
    verify(sender).send(message);
    doThrow(new MailSendException("SMTP test failure")).when(sender).send(message);
    assertThat(
            mailer.send(
                "parent@example.test", null, "{{EMAIL_URL}}", "{{EMAIL_CODE}}", Instant.now()))
        .isFalse();
  }
}
