package com.ems.teachmate.notification.application.port.in;

import java.util.UUID;

public interface AssignmentNotificationConsumer {
  void consume(
      UUID eventId,
      UUID workspaceId,
      UUID assessmentId,
      UUID assignmentId,
      UUID assignedBy,
      String correlationId);
}
