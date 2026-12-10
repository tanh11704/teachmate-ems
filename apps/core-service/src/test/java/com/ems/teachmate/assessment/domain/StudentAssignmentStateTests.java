package com.ems.teachmate.assessment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.StudentAssignmentState;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class StudentAssignmentStateTests {
  private static final Instant OPENS = Instant.parse("2026-12-04T08:00:00Z");
  private static final Instant CLOSES = OPENS.plusSeconds(3600);

  @Test
  void usesHalfOpenWindow() {
    assertThat(at(OPENS.minusNanos(1), 0)).isEqualTo(StudentAssignmentState.UPCOMING);
    assertThat(at(OPENS, 0)).isEqualTo(StudentAssignmentState.OPEN);
    assertThat(at(CLOSES.minusNanos(1), 1)).isEqualTo(StudentAssignmentState.OPEN);
    assertThat(at(CLOSES, 0)).isEqualTo(StudentAssignmentState.MISSED);
    assertThat(at(CLOSES, 1)).isEqualTo(StudentAssignmentState.COMPLETED);
    assertThat(at(OPENS, 2)).isEqualTo(StudentAssignmentState.COMPLETED);
  }

  @Test
  void onlyOpenIsStartableAndRemainingNeverGoesBelowZero() {
    for (StudentAssignmentState state : StudentAssignmentState.values()) {
      assertThat(state.startable()).isEqualTo(state == StudentAssignmentState.OPEN);
    }
    assertThat(StudentAssignmentState.remaining(2, 1)).isEqualTo(1);
    assertThat(StudentAssignmentState.remaining(2, 3)).isZero();
    assertThatThrownBy(() -> at(OPENS, -1))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            error -> {
              assertThat(error.error()).isEqualTo(AssessmentPolicyError.INVALID_ASSESSMENT_POLICY);
              assertThat(error.field()).isEqualTo("attemptsUsed");
            });
  }

  private static StudentAssignmentState at(Instant now, int used) {
    return StudentAssignmentState.of(OPENS, CLOSES, 2, used, false, now);
  }
}
