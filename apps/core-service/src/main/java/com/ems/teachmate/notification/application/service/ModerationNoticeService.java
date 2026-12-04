package com.ems.teachmate.notification.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.notification.application.port.in.ModerationNotices;
import com.ems.teachmate.notification.application.port.out.NotificationStore;
import com.ems.teachmate.notification.domain.ModerationLockEmail;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.domain.Notice.DeliveryStatus;
import com.ems.teachmate.notification.domain.NotificationType;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class ModerationNoticeService implements ModerationNotices {
  private final NotificationStore store;
  private final AccountLookupUseCase accounts;
  private final Clock clock;

  @Override
  public void notify(UUID recipientId, UUID dedupeEventId, String title, String body) {
    UUID platformId =
        accounts
            .platformWorkspaceId()
            .orElseThrow(() -> new IllegalStateException("Thiếu workspace PLATFORM."));
    store.insert(
        new Notice(
            UUID.randomUUID(),
            dedupeEventId,
            platformId,
            recipientId,
            null,
            clock.instant(),
            null,
            DeliveryStatus.SKIPPED,
            0,
            NotificationType.MODERATION,
            title,
            body));
  }

  @Override
  public void enqueueLockEmail(
      UUID recipientId, UUID decisionId, Instant appealDeadline, String correlationId) {
    store.enqueueLockEmail(
        new ModerationLockEmail(decisionId, recipientId, appealDeadline, correlationId, 0),
        clock.instant());
  }
}
