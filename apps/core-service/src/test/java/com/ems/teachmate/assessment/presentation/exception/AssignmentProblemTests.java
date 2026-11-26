package com.ems.teachmate.assessment.presentation.exception;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.mock.web.MockHttpServletResponse;

class AssignmentProblemTests {
  @Test
  void duplicateProblemIdentifiesEnrollmentAndUsesMeaningfulPointers() {
    AssessmentAssignment.Recipient recipient =
        new AssessmentAssignment.Recipient(UUID.randomUUID(), UUID.randomUUID());
    AssessmentPolicyExceptionHandler handler = new AssessmentPolicyExceptionHandler();
    for (AssignmentTargetType target : AssignmentTargetType.values()) {
      AssignmentRecipientsException error =
          AssignmentRecipientsException.duplicate(
              target, List.of(recipient), Set.of(recipient.studentId()));
      ResponseEntity<ProblemDetail> response = handler.policy(error, new MockHttpServletResponse());
      assertThat(response.getStatusCode().value()).isEqualTo(409);
      assertThat(response.getBody().getProperties())
          .containsEntry("code", "ASSIGNMENT_DUPLICATE_RECIPIENT")
          .containsEntry("duplicateEnrollmentIds", List.of(recipient.enrollmentId()));
      assertThat(response.getBody().getProperties().get("errors").toString())
          .contains(target == AssignmentTargetType.CLASSROOM ? "/classroomId" : "/enrollmentIds/0");
      if (target == AssignmentTargetType.CLASSROOM)
        assertThat(response.getBody().getProperties().get("errors").toString())
            .doesNotContain("/enrollmentIds/");
    }
  }

  @Test
  void classroomAndGroupErrorsAreAssignmentSpecific() {
    AssessmentPolicyExceptionHandler handler = new AssessmentPolicyExceptionHandler();
    for (AssessmentPolicyError code :
        List.of(
            AssessmentPolicyError.ASSIGNMENT_CLASSROOM_NOT_FOUND,
            AssessmentPolicyError.ASSIGNMENT_GROUP_LABEL_INVALID,
            AssessmentPolicyError.ASSIGNMENT_TARGET_INVALID,
            AssessmentPolicyError.ASSIGNMENT_CONCEPTS_NOT_ALLOWED)) {
      String field =
          switch (code) {
            case ASSIGNMENT_CLASSROOM_NOT_FOUND -> "classroomId";
            case ASSIGNMENT_TARGET_INVALID -> "targetType";
            case ASSIGNMENT_CONCEPTS_NOT_ALLOWED -> "conceptIds";
            default -> "groupLabel";
          };
      ResponseEntity<ProblemDetail> response =
          handler.policy(new AssessmentPolicyException(code, field), new MockHttpServletResponse());
      assertThat(response.getStatusCode().value())
          .isEqualTo(field.equals("classroomId") ? 404 : 422);
      assertThat(response.getBody().getProperties()).containsEntry("code", code.name());
      assertThat(response.getBody().getProperties().get("errors").toString()).contains("/" + field);
    }
  }
}
