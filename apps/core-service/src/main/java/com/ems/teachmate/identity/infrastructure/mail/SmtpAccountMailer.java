package com.ems.teachmate.identity.infrastructure.mail;

import com.ems.teachmate.identity.application.port.out.AccountMailer;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

@Component
@Slf4j
@ConditionalOnProperty(name = "teachmate.auth.mail.enabled", havingValue = "true")
class SmtpAccountMailer implements AccountMailer {
  private static final DateTimeFormatter VIETNAM_TIME =
      DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy")
          .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
  private final JavaMailSender sender;
  private final String from;

  SmtpAccountMailer(JavaMailSender sender, @Value("${teachmate.auth.mail.from}") String from) {
    this.sender = sender;
    this.from = from;
  }

  public void sendVerification(String recipient, String verifyUrl, Instant expiresAt) {
    send(
        recipient,
        "Xác minh email TeachMate",
        """
      <h1>Xác minh email TeachMate</h1>
      <p>Nhập mật khẩu bạn đã dùng khi đăng ký để hoàn tất xác minh.</p>
      <a href="%s" style="display:inline-block;padding:14px 22px;background:#5b67ed;color:#fff;text-decoration:none;border-radius:12px">Xác minh email</a>
      <p>Liên kết hết hạn lúc %s.</p>
      <p>Nếu bạn không đăng ký, hãy bỏ qua email này; tài khoản sẽ không được kích hoạt.</p>
      """
            .formatted(
                HtmlUtils.htmlEscape(verifyUrl),
                HtmlUtils.htmlEscape(VIETNAM_TIME.format(expiresAt))));
  }

  public void sendRegistrationNotice(String recipient, String loginUrl) {
    send(
        recipient,
        "Thông báo đăng ký TeachMate",
        """
      <h1>Thông báo đăng ký TeachMate</h1>
      <p>Có người vừa dùng email này để đăng ký TeachMate. Bạn đã có tài khoản — hãy đăng nhập tại
      <a href="%s">TeachMate</a>; nếu không phải bạn, không cần làm gì.</p>
      """
            .formatted(HtmlUtils.htmlEscape(loginUrl)));
  }

  private void send(String recipient, String subject, String content) {
    try {
      MimeMessage message = sender.createMimeMessage();
      MimeMessageHelper helper =
          new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
      helper.setFrom(from);
      helper.setTo(recipient);
      helper.setSubject(subject);
      helper.setText(
          "<!doctype html><html lang=\"vi\"><body style=\"margin:0;background:#f6f7fb;font-family:Arial,sans-serif;color:#172033\"><div style=\"max-width:600px;margin:32px auto;padding:32px;background:#fff;border:1px solid #e3e6ef;border-radius:20px\"><p>TeachMate</p>"
              + content
              + "</div></body></html>",
          true);
      sender.send(message);
    } catch (MessagingException | MailException exception) {
      log.warn("Không thể gửi email tài khoản qua SMTP.");
    }
  }
}
