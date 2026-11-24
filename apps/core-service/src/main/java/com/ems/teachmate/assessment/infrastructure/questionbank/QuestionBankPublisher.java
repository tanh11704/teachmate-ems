package com.ems.teachmate.assessment.infrastructure.questionbank;

import com.ems.teachmate.assessment.application.port.out.QuestionPublisher;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.questionbank.application.port.in.QuestionSnapshotUseCase;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class QuestionBankPublisher implements QuestionPublisher {
  private final QuestionSnapshotUseCase snapshots;

  public void pin(TenantContext tenant, UUID publicationId, UUID questionId, int version) {
    try {
      snapshots.publish(tenant, publicationId, questionId, version);
    } catch (QuestionVersionConflictException e) {
      throw new AssessmentPolicyException(
          AssessmentPolicyError.ASSESSMENT_PUBLICATION_CONFLICT, null);
    } catch (QuestionNotReadyException e) {
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ITEM_NOT_READY, null);
    } catch (QuestionAccessDeniedException e) {
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
    } catch (QuestionNotFoundException e) {
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ITEM_NOT_FOUND, null);
    }
  }
}
