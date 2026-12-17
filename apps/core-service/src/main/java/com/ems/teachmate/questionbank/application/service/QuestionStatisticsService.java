package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.questionbank.application.command.ApplyQuestionContributionCommand;
import com.ems.teachmate.questionbank.application.port.in.QuestionStatisticsUseCase;
import com.ems.teachmate.questionbank.application.port.out.QuestionAnalyticsConsent;
import com.ems.teachmate.questionbank.application.port.out.QuestionStatisticsProjection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
@Transactional
@RequiredArgsConstructor
public class QuestionStatisticsService implements QuestionStatisticsUseCase {
  private final QuestionStatisticsProjection projection;
  private final QuestionAnalyticsConsent consent;

  @Override
  public void apply(ApplyQuestionContributionCommand command) {
    if (!consent.enforcementActive()) {
      projection.apply(command);
    } else if (consent.eligible(command.workspaceId(), command.attemptId())) {
      projection.applyWithoutRebuildingHistory(command);
    } else {
      log.debug(
          "Skipped question statistics attemptId={} questionId={}",
          command.attemptId(),
          command.questionId());
    }
  }

  @Override
  public void reconcileAll() {
    if (consent.enforcementActive()) {
      log.info(
          "Skipping question statistics reconciliation while consent enforcement is active: "
              + "the full rebuild reuses historical contributions without per-student eligibility");
      return;
    }
    projection.rebuildAll();
  }
}
