package com.ems.teachmate.notification.infrastructure.mail;

import com.ems.teachmate.notification.application.port.out.NotificationMailer;
import com.ems.teachmate.notification.domain.Notice;
import java.net.URI;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "teachmate.notification.mail.enabled", havingValue = "true")
public class SmtpNotificationMailer implements NotificationMailer {
  private static final DateTimeFormatter APPEAL_DEADLINE =
      DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm '(Asia/Ho_Chi_Minh)'", Locale.ROOT)
          .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
  private final JavaMailSender sender;
  private final String from;
  private final String portalUrl;

  public SmtpNotificationMailer(
      JavaMailSender sender,
      @Value("${teachmate.notification.mail.from}") String from,
      @Value("${teachmate.notification.student-url}") String portalUrl) {
    URI url = URI.create(portalUrl);
    if (!java.util.Set.of("http", "https").contains(url.getScheme())
        || url.getHost() == null
        || url.getUserInfo() != null
        || url.getQuery() != null
        || url.getFragment() != null)
      throw new IllegalArgumentException("URL cổng học sinh không hợp lệ.");
    this.sender = sender;
    this.from = from;
    this.portalUrl = portalUrl.replaceAll("/+$", "");
  }

  public void send(String recipient, UUID id) {
    sendMessage(
        recipient,
        Notice.TITLE,
        Notice.BODY + "\n\nĐăng nhập để xem thông báo: " + portalUrl + "/notifications/" + id);
  }

  @Override
  public void sendModerationLock(String recipient, Instant appealDeadline) {
    sendMessage(
        recipient,
        "Thông báo tạm khóa tài khoản TeachMate",
        "Tài khoản TeachMate của bạn đã bị tạm khóa do vi phạm quy định cộng đồng. "
            + "Nếu bạn cho rằng đây là nhầm lẫn, hãy liên hệ kênh hỗ trợ trong vòng 14 ngày."
            + "\n\nHạn khiếu nại: "
            + APPEAL_DEADLINE.format(appealDeadline));
  }

  private void sendMessage(String recipient, String title, String body) {
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(from);
    message.setTo(recipient);
    message.setSubject(title);
    message.setText(body);
    try {
      sender.send(message);
    } catch (org.springframework.mail.MailException exception) {
      throw new com.ems.teachmate.notification.application.port.out
          .NotificationMailDeliveryException();
    }
  }
}
