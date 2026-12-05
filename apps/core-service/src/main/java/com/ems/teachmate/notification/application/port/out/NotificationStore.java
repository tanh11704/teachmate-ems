package com.ems.teachmate.notification.application.port.out;

import com.ems.teachmate.notification.domain.ModerationLockEmail;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.domain.Notice.DeliveryStatus;
import com.ems.teachmate.notification.domain.NotificationPreference;
import java.time.Instant;
import java.util.*;

public interface NotificationStore {
  List<NotificationPreference> preferences(UUID accountId);

  void setPreference(UUID accountId, NotificationPreference preference, Instant now);

  boolean emailOptIn(UUID accountId);

  boolean emailOptInFor(UUID accountId, Instant assignedAt);

  void setEmailOptIn(UUID accountId, boolean enabled, Instant now);

  void insert(Notice notice);

  List<Notice> inbox(UUID accountId, int page, int size);

  List<Notice> moderationInbox(UUID accountId, int page, int size);

  Optional<Notice> find(UUID accountId, UUID id);

  void markRead(UUID accountId, UUID id, Instant now);

  List<Notice> lockPending(Instant now, int size);

  void delivery(Notice notice, DeliveryStatus status, int attempts, Instant nextAttemptAt);

  void enqueueLockEmail(ModerationLockEmail email, Instant now);

  List<ModerationLockEmail> lockPendingModerationEmails(Instant now, int size);

  void moderationEmailDelivery(
      ModerationLockEmail email, DeliveryStatus status, int attempts, Instant nextAttemptAt);
}
