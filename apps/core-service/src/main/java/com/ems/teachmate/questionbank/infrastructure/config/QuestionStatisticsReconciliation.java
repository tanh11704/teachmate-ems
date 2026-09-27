package com.ems.teachmate.questionbank.infrastructure.config;

import com.ems.teachmate.questionbank.application.port.in.QuestionStatisticsUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    name = "teachmate.question.statistics.reconciliation-enabled",
    havingValue = "true")
class QuestionStatisticsReconciliation {
  private final QuestionStatisticsUseCase statistics;

  @Scheduled(cron = "${teachmate.question.statistics.reconciliation-cron:0 15 3 * * *}")
  void reconcile() {
    statistics.reconcileAll();
  }
}
