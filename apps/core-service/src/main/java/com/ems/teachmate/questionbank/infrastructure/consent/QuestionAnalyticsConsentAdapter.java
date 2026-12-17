package com.ems.teachmate.questionbank.infrastructure.consent;

import com.ems.teachmate.attempt.application.port.in.AttemptStudentLookup;
import com.ems.teachmate.consent.application.port.in.ProcessingEligibilityUseCase;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import com.ems.teachmate.questionbank.application.port.out.QuestionAnalyticsConsent;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class QuestionAnalyticsConsentAdapter implements QuestionAnalyticsConsent {
  private final AttemptStudentLookup attempts;
  private final ProcessingEligibilityUseCase eligibility;

  public boolean enforcementActive() {
    return eligibility.isEnforcementActive();
  }

  public boolean eligible(UUID workspaceId, UUID attemptId) {
    return workspaceId != null
        && attempts
            .findStudent(workspaceId, attemptId)
            .filter(
                student ->
                    eligibility.eligibleForProcessing(
                        student, ProcessingPurpose.LEARNING_ANALYTICS))
            .isPresent();
  }
}
