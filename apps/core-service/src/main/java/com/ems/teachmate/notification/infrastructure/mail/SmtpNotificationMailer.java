package com.ems.teachmate.notification.infrastructure.mail;

import com.ems.teachmate.notification.application.port.out.NotificationMailer;
import com.ems.teachmate.notification.domain.Notice;
import java.net.URI;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "teachmate.notification.mail.enabled", havingValue = "true")
public class SmtpNotificationMailer implements NotificationMailer {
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
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(from);
    message.setTo(recipient);
    message.setSubject(Notice.TITLE);
    message.setText(
        Notice.BODY + "\n\nĐăng nhập để xem thông báo: " + portalUrl + "/notifications/" + id);
    try {
      sender.send(message);
    } catch (org.springframework.mail.MailException exception) {
      throw new com.ems.teachmate.notification.application.port.out
          .NotificationMailDeliveryException();
    }
  }
}
