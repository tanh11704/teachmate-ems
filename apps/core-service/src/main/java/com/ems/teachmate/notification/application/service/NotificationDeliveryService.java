package com.ems.teachmate.notification.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility;
import com.ems.teachmate.identity.application.port.in.NotificationContactLookup;
import com.ems.teachmate.notification.application.port.out.*;
import com.ems.teachmate.notification.domain.ModerationLockEmail;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.domain.Notice.DeliveryStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationDeliveryService {
  private final NotificationStore store;
  private final NotificationContactLookup contacts;
  private final AssignmentEligibility eligibility;
  private final NotificationMailer mailer;
  private final Clock clock;

  @Transactional
  public void deliver(int batchSize, int maxAttempts) {
    Instant now = clock.instant();
    for (Notice notice : store.lockPending(now, batchSize)) {
      AssignmentEligibility.Eligibility access =
          eligibility.check(notice.recipientId(), notice.assignmentId(), now);
      Optional<String> email = contacts.verifiedEmail(notice.recipientId());
      if (!store.emailOptInFor(notice.recipientId(), notice.createdAt())
          || email.isEmpty()
          || !access.eligible()
          || !notice.workspaceId().equals(access.workspaceId())) {
        store.delivery(notice, DeliveryStatus.SKIPPED, notice.attempts(), now);
        continue;
      }
      int attempt = notice.attempts() + 1;
      try {
        mailer.send(email.get(), notice.id());
        store.delivery(notice, DeliveryStatus.SENT, attempt, now);
      } catch (NotificationMailDeliveryException exception) {
        // Never retain/log SMTP exception messages: they may contain addresses and credentials.
        store.delivery(
            notice,
            attempt >= maxAttempts ? DeliveryStatus.FAILED : DeliveryStatus.PENDING,
            attempt,
            nextAttempt(now, attempt));
      }
    }
  }

  @Transactional
  public void deliverModerationLocks(int batchSize, int maxAttempts) {
    Instant now = clock.instant();
    for (ModerationLockEmail notice : store.lockPendingModerationEmails(now, batchSize)) {
      Optional<String> email = contacts.verifiedModerationEmail(notice.recipientId());
      if (email.isEmpty()) {
        store.moderationEmailDelivery(notice, DeliveryStatus.SKIPPED, notice.attempts(), now);
        continue;
      }
      int attempt = notice.attempts() + 1;
      try {
        mailer.sendModerationLock(email.get(), notice.appealDeadline());
        store.moderationEmailDelivery(notice, DeliveryStatus.SENT, attempt, now);
      } catch (NotificationMailDeliveryException exception) {
        log.warn(
            "Gửi email khóa tài khoản thất bại; correlationId={}, attempt={}",
            notice.correlationId(),
            attempt);
        store.moderationEmailDelivery(
            notice,
            attempt >= maxAttempts ? DeliveryStatus.FAILED : DeliveryStatus.PENDING,
            attempt,
            nextAttempt(now, attempt));
      }
    }
  }

  private static Instant nextAttempt(Instant now, int attempt) {
    return now.plusSeconds(Math.min(3600, 30L << Math.min(attempt - 1, 20)));
  }
}
