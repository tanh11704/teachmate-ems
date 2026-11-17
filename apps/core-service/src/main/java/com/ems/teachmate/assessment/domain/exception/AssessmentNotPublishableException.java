package com.ems.teachmate.assessment.domain.exception;

import com.ems.teachmate.assessment.domain.model.PublicationBlocker;
import java.util.List;

public class AssessmentNotPublishableException extends AssessmentPolicyException {
  private final List<PublicationBlocker> blockers;

  public AssessmentNotPublishableException(List<PublicationBlocker> blockers) {
    super(
        blockers.stream().anyMatch(b -> b.code() == PublicationBlocker.Code.FEEDBACK_FROZEN)
            ? AssessmentPolicyError.ASSESSMENT_FEEDBACK_FROZEN
            : AssessmentPolicyError.ASSESSMENT_NOT_PUBLISHABLE,
        null);
    this.blockers = List.copyOf(blockers);
  }

  public List<PublicationBlocker> blockers() {
    return blockers;
  }
}
