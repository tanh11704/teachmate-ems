package com.ems.teachmate.notification.infrastructure.mail;

import com.ems.teachmate.notification.application.service.NotificationDeliveryService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "teachmate.notification.mail.enabled", havingValue = "true")
public class NotificationMailJob {
  private final NotificationDeliveryService delivery;
  private final int batchSize;
  private final int maxAttempts;

  public NotificationMailJob(
      NotificationDeliveryService delivery,
      @Value("${teachmate.notification.mail.batch-size:20}") int batchSize,
      @Value("${teachmate.notification.mail.max-attempts:5}") int maxAttempts) {
    if (batchSize < 1 || batchSize > 100 || maxAttempts < 1 || maxAttempts > 20)
      throw new IllegalArgumentException("Cấu hình gửi thông báo không hợp lệ.");
    this.delivery = delivery;
    this.batchSize = batchSize;
    this.maxAttempts = maxAttempts;
  }

  @Scheduled(fixedDelayString = "${teachmate.notification.mail.delay:PT10S}")
  public void run() {
    delivery.deliver(batchSize, maxAttempts);
  }

  @Scheduled(fixedDelayString = "${teachmate.notification.mail.delay:PT10S}")
  public void runModerationLocks() {
    delivery.deliverModerationLocks(batchSize, maxAttempts);
  }
}
