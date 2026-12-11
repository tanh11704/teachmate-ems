package com.ems.teachmate.notification.application.port.in;

import java.time.Instant;
import java.util.UUID;

public interface ModerationNotices {
  void notify(UUID recipientId, UUID dedupeEventId, String title, String body);

  void enqueueLockEmail(
      UUID recipientId, UUID decisionId, Instant appealDeadline, String correlationId);
}
