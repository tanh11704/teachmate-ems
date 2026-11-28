package com.ems.teachmate.notification.infrastructure.mail;

import com.ems.teachmate.notification.application.port.out.NotificationMailer;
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
    return (recipient, id) -> {
      throw new com.ems.teachmate.notification.application.port.out
          .NotificationMailDeliveryException();
    };
  }
}
