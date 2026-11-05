package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.QuestionRepetitionSelection;
import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.port.out.SelectionDecisionWriter.SelectionDecisionRecord;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class QuestionRepetitionService implements QuestionRepetitionSelection {
  private final AssessmentReader reader;
  private final QuestionExposureHistory history;
  private final SelectionDecisionWriter writer;
  private final Clock clock;

  public QuestionRepetitionService(
      AssessmentReader reader,
      QuestionExposureHistory history,
      SelectionDecisionWriter writer,
      Clock clock) {
    this.reader = reader;
    this.history = history;
    this.writer = writer;
    this.clock = clock;
  }

  @Override
  public RepetitionDecision select(
      TenantContext tenant,
      UUID assessmentId,
      int policyVersion,
      UUID studentAccountId,
      List<UUID> candidateQuestionIds,
      int requestedCount) {
    PolicySnapshot snapshot =
        reader
            .snapshot(tenant, assessmentId, policyVersion)
            .orElseThrow(
                () ->
                    new AssessmentPolicyException(
                        AssessmentPolicyError.ASSESSMENT_NOT_FOUND, null));
    RepetitionPolicy.validateCandidates(candidateQuestionIds, requestedCount);
    Instant now = clock.instant();
    RepetitionSelection selection =
        snapshot
            .policy()
            .repetition()
            .select(
                candidateQuestionIds,
                requestedCount,
                history.find(tenant, studentAccountId, candidateQuestionIds),
                now);
    UUID decisionId = UUID.randomUUID();
    writer.append(
        tenant,
        new SelectionDecisionRecord(
            decisionId, assessmentId, policyVersion, studentAccountId, selection, now));
    return new RepetitionDecision(decisionId, policyVersion, selection);
  }
}
