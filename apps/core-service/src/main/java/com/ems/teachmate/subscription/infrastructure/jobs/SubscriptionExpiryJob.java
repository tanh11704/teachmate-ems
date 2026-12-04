package com.ems.teachmate.subscription.infrastructure.jobs;

import com.ems.teachmate.observability.JobCorrelation;
import com.ems.teachmate.subscription.application.port.in.SubscriptionAdministrationUseCase;
import com.ems.teachmate.subscription.application.port.out.SubscriptionStore;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
    prefix = "teachmate.subscription.expiry",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
public class SubscriptionExpiryJob {
  private static final Logger LOG = LoggerFactory.getLogger(SubscriptionExpiryJob.class);
  private final SubscriptionStore store;
  private final SubscriptionAdministrationUseCase service;
  private final Clock clock;

  public SubscriptionExpiryJob(
      SubscriptionStore store, SubscriptionAdministrationUseCase service, Clock clock) {
    this.store = store;
    this.service = service;
    this.clock = clock;
  }

  @Scheduled(fixedDelayString = "${teachmate.subscription.expiry.sweep-delay:60000}")
  public void sweep() {
    JobCorrelation.run("subscription-expiry", this::runCycle);
  }

  private void runCycle() {
    Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    for (UUID id : store.findOpenEndedBefore(now, 100)) {
      try {
        service.expireDue(id);
      } catch (RuntimeException failure) {
        LOG.warn("Không thể ghi nhận hết hạn đăng ký dịch vụ id={}", id, failure);
      }
    }
  }
}
