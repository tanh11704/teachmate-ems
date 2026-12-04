package com.ems.teachmate.notification.infrastructure.mail;

import com.ems.teachmate.notification.application.port.out.NotificationMailDeliveryException;
import com.ems.teachmate.notification.application.port.out.NotificationMailer;
import java.time.Instant;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class NotificationMailConfiguration {
  @Bean
  @ConditionalOnProperty(
      name = "teachmate.notification.mail.enabled",
      havingValue = "false",
      matchIfMissing = true)
  NotificationMailer disabledNotificationMailer() {
    return new NotificationMailer() {
      @Override
      public void send(String recipient, UUID id) {
        throw new NotificationMailDeliveryException();
      }

      @Override
      public void sendModerationLock(String recipient, Instant appealDeadline) {
        throw new NotificationMailDeliveryException();
      }
    };
  }
}
