package com.ems.teachmate.organization.infrastructure.mail;

import com.ems.teachmate.organization.application.port.out.InvitationMailer;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "teachmate.invitations.mail.enabled", havingValue = "true")
class SmtpInvitationMailer implements InvitationMailer {
  private static final DateTimeFormatter VIETNAM_TIME =
      DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy")
          .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
  private static final Map<String, String> ROLE_NAMES =
      Map.of("ORG_MANAGER", "Quản lý tổ chức", "TEACHER", "Giáo viên", "REVIEWER", "Người duyệt");

  private final JavaMailSender mailSender;

  @Value("${teachmate.invitations.mail.from}")
  private String from;

  @Override
  public boolean send(
      String recipient,
      String organizationName,
      String role,
      String acceptUrl,
      String code,
      Instant expiresAt) {
    MimeMessage message = mailSender.createMimeMessage();
    try {
      MimeMessageHelper helper =
          new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
      helper.setFrom(from);
      helper.setTo(recipient);
      helper.setSubject(
          "Lời mời tham gia " + organizationName.replaceAll("[\\r\\n]", " ") + " trên TeachMate");
      helper.setText(
          html(
              organizationName,
              ROLE_NAMES.getOrDefault(role, role),
              acceptUrl,
              code,
              VIETNAM_TIME.format(expiresAt)),
          true);
      mailSender.send(message);
      return true;
    } catch (jakarta.mail.MessagingException | MailException exception) {
      log.warn("Không thể gửi email lời mời qua SMTP", exception);
      return false;
    }
  }

  private String html(
      String organizationName, String role, String acceptUrl, String code, String expiresAt) {
    String safeName = HtmlUtils.htmlEscape(organizationName);
    String safeRole = HtmlUtils.htmlEscape(role);
    String safeUrl = HtmlUtils.htmlEscape(acceptUrl);
    String safeCode = HtmlUtils.htmlEscape(code);
    return """
        <!doctype html>
        <html lang="vi"><body style="margin:0;background:#f6f7fb;font-family:Arial,sans-serif;color:#172033">
          <div style="max-width:600px;margin:32px auto;padding:32px;background:#fff;border:1px solid #e3e6ef;border-radius:20px">
            <p style="color:#5b67ed;font-weight:700;letter-spacing:.12em">TeachMate</p>
            <h1 style="font-size:28px;margin:16px 0">Bạn được mời tham gia %s</h1>
            <p style="line-height:1.7;color:#697386">Vai trò của bạn: <strong style="color:#172033">%s</strong></p>
            <a href="%s" style="display:inline-block;margin:20px 0;padding:14px 22px;background:#5b67ed;color:#fff;text-decoration:none;border-radius:12px;font-weight:700">Chấp nhận lời mời</a>
            <p style="color:#697386">Hoặc nhập mã:</p>
            <p style="font-size:24px;font-weight:800;letter-spacing:.18em">%s</p>
            <p style="font-size:13px;color:#8a93a6">Lời mời hết hạn lúc %s. Không chia sẻ email này cho người khác.</p>
          </div>
        </body></html>
        """
        .formatted(safeName, safeRole, safeUrl, safeCode, HtmlUtils.htmlEscape(expiresAt));
  }
}
