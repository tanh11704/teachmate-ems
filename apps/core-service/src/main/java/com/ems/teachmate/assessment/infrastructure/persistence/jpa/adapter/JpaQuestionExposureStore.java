package com.ems.teachmate.assessment.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.assessment.domain.model.QuestionExposureStats.ExposureOutcome;
import com.ems.teachmate.assessment.domain.model.RepetitionSelection.*;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.entity.SelectionDecisionEntity;
import com.ems.teachmate.assessment.infrastructure.persistence.jpa.repository.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class JpaQuestionExposureStore implements QuestionExposureHistory, SelectionDecisionWriter {
  private final QuestionExposureRepository exposures;
  private final SelectionDecisionRepository decisions;

  public JpaQuestionExposureStore(
      QuestionExposureRepository exposures, SelectionDecisionRepository decisions) {
    this.exposures = exposures;
    this.decisions = decisions;
  }

  @Override
  public Map<UUID, QuestionExposureStats> find(
      TenantContext tenant, UUID studentAccountId, Collection<UUID> questionIds) {
    if (questionIds.isEmpty()) return Map.of();
    Map<UUID, QuestionExposureStats> result = new HashMap<>();
    for (QuestionExposureRepository.HistoryRow row :
        exposures.history(tenant.tenantId(), studentAccountId, questionIds)) {
      result.put(
          row.getQuestionId(),
          new QuestionExposureStats(
              row.getQuestionId(),
              row.getExposureCount(),
              row.getLastExposedAt(),
              row.getLastOutcome() == null ? null : ExposureOutcome.valueOf(row.getLastOutcome())));
    }
    return Map.copyOf(result);
  }

  @Override
  public void recordExposure(
      TenantContext tenant,
      UUID studentAccountId,
      UUID attemptId,
      UUID questionId,
      Instant submittedAt) {
    exposures.record(tenant.tenantId(), studentAccountId, attemptId, questionId, submittedAt);
  }

  @Override
  public void reviseOutcome(
      TenantContext tenant,
      UUID attemptId,
      UUID questionId,
      ExposureOutcome outcome,
      Instant recordedAt) {
    exposures.revise(
        tenant.tenantId(),
        attemptId,
        questionId,
        outcome == null ? null : outcome.name(),
        outcome == null ? null : recordedAt);
  }

  @Override
  public void recordOutcome(
      TenantContext tenant,
      UUID attemptId,
      UUID questionId,
      ExposureOutcome outcome,
      Instant recordedAt) {
    exposures.outcome(tenant.tenantId(), attemptId, questionId, outcome.name(), recordedAt);
  }

  @Override
  public void append(TenantContext tenant, SelectionDecisionRecord decision) {
    RepetitionSelection selection = decision.selection();
    SelectionDecisionEntity row = new SelectionDecisionEntity();
    row.setId(decision.id());
    row.setAssessmentId(decision.assessmentId());
    row.setWorkspaceId(tenant.tenantId());
    row.setPolicyVersion(decision.policyVersion());
    row.setStudentAccountId(decision.studentAccountId());
    row.setRequestedCount(selection.requestedCount());
    row.setShortfall(selection.shortfall());
    row.setTargetUnseenCount(selection.targetUnseenCount());
    row.setRatioAdjusted(selection.ratioAdjusted());
    row.setExcludedAlreadySeen(selection.excluded().getOrDefault(ExclusionReason.ALREADY_SEEN, 0));
    row.setExcludedNotPreviouslyIncorrect(
        selection.excluded().getOrDefault(ExclusionReason.NOT_PREVIOUSLY_INCORRECT, 0));
    row.setExcludedWithinInterval(
        selection.excluded().getOrDefault(ExclusionReason.WITHIN_REUSE_INTERVAL, 0));
    row.setExcludedLimitReached(
        selection.excluded().getOrDefault(ExclusionReason.EXPOSURE_LIMIT_REACHED, 0));
    row.setDecidedAt(decision.decidedAt());
    decisions.append(tenant.tenantId(), row);
    int position = 0;
    for (SelectedQuestion item : selection.selected()) {
      decisions.appendItem(
          tenant.tenantId(), decision.id(), position++, item.questionId(), item.reason().name());
    }
  }
}
