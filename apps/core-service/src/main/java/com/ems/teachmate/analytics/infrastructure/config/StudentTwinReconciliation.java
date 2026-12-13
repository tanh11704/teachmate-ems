package com.ems.teachmate.analytics.infrastructure.config;

import com.ems.teachmate.analytics.application.port.in.StudentTwinIngestion;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "teachmate.student-twin.reconciliation-enabled", havingValue = "true")
class StudentTwinReconciliation {
  private final StudentTwinIngestion ingestion;

  @Scheduled(cron = "${teachmate.student-twin.reconciliation-cron:0 25 3 * * *}")
  void reconcile() {
    ingestion.reconcile(100);
  }
}
