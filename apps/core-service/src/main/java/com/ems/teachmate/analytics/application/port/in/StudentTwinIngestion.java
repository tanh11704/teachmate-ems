package com.ems.teachmate.analytics.application.port.in;

import java.util.UUID;

public interface StudentTwinIngestion {
  void ingest(
      UUID eventId, UUID workspaceId, UUID attemptId, int scoreVersion, String correlationId);

  void reconcile(int batchSize);
}
