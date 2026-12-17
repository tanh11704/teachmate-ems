package com.ems.teachmate.notification.application.port.in;

import java.util.UUID;

public interface ResultNotices {
  void scoreRevised(UUID workspaceId, UUID recipientId, UUID assignmentId, UUID dedupeId);
}
