package com.ems.teachmate.guardian.infrastructure.mail;

import com.ems.teachmate.guardian.application.port.out.GuardianInvitationMailer;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.*;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "teachmate.invitations.mail.enabled", havingValue = "true")
class SmtpGuardianInvitationMailer implements GuardianInvitationMailer {
  private final JavaMailSender mailSender;

  @Value("${teachmate.invitations.mail.from}")
  private String from;

  public boolean send(String email, String name, String url, String code, Instant expiry) {
    try {
      MimeMessage message = mailSender.createMimeMessage();
      MimeMessageHelper helper =
          new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
      helper.setFrom(from);
      helper.setTo(email);
      helper.setSubject("Xác nhận liên kết phụ huynh trên TeachMate");
      String student =
          name == null || name.isBlank()
              ? "học sinh"
              : "học sinh " + name.replaceAll("[\r\n]", " ");
      String date =
          DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy")
              .withZone(ZoneId.of("Asia/Ho_Chi_Minh"))
              .format(expiry);
      helper.setText(
          "Bạn được mời liên kết với "
              + student
              + ".\nChỉ xác nhận nếu đây là con của bạn.\nMã xác nhận: "
              + code
              + "\nHoặc mở: "
              + url
              + "\nHết hạn lúc "
              + date
              + ". Không chia sẻ mã hoặc email này.",
          false);
      mailSender.send(message);
      return true;
    } catch (jakarta.mail.MessagingException | MailException exception) {
      // SMTP exceptions may contain recipient PII or message content. Never log them.
      return false;
    }
  }
}
