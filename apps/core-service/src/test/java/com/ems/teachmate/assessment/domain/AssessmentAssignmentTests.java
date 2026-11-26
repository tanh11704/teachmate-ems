package com.ems.teachmate.assessment.domain;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class AssessmentAssignmentTests {
  private final UUID id = UUID.randomUUID(),
      workspace = UUID.randomUUID(),
      assessment = UUID.randomUUID(),
      publication = UUID.randomUUID(),
      classroom = UUID.randomUUID(),
      actor = UUID.randomUUID(),
      concept = UUID.randomUUID();
  private final Instant opens = Instant.parse("2099-01-01T00:00:00Z"),
      closes = opens.plusSeconds(3600);
  private final AssessmentAssignment.Recipient recipient =
      new AssessmentAssignment.Recipient(UUID.randomUUID(), UUID.randomUUID());

  private AssessmentAssignment assignment(
      AssignmentKind kind,
      AssignmentTargetType target,
      String label,
      List<AssessmentAssignment.Recipient> recipients,
      List<UUID> concepts,
      boolean confirmed,
      Instant close) {
    return new AssessmentAssignment(
        id,
        workspace,
        assessment,
        publication,
        classroom,
        kind,
        target,
        label,
        opens,
        close,
        recipients,
        concepts,
        confirmed ? actor : null,
        confirmed ? opens : null,
        actor,
        opens);
  }

  @Test
  void groupLabelIsTrimmedAndMandatory() {
    assertThat(
            assignment(
                    AssignmentKind.STANDARD,
                    AssignmentTargetType.GROUP,
                    "  Nhóm A  ",
                    List.of(recipient),
                    List.of(),
                    false,
                    closes)
                .groupLabel())
        .isEqualTo("Nhóm A");
    for (String label : Arrays.asList(null, " ", "x".repeat(81)))
      assertThatThrownBy(
              () ->
                  assignment(
                      AssignmentKind.STANDARD,
                      AssignmentTargetType.GROUP,
                      label,
                      List.of(recipient),
                      List.of(),
                      false,
                      closes))
          .isInstanceOf(AssessmentPolicyException.class)
          .extracting("field")
          .isEqualTo("groupLabel");
  }

  @Test
  void rejectsEmptyDuplicateRecipientsAndInvalidWindow() {
    assertThatThrownBy(
            () ->
                assignment(
                    AssignmentKind.STANDARD,
                    AssignmentTargetType.STUDENTS,
                    null,
                    List.of(),
                    List.of(),
                    false,
                    closes))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () ->
                assignment(
                    AssignmentKind.STANDARD,
                    AssignmentTargetType.STUDENTS,
                    null,
                    List.of(recipient, recipient),
                    List.of(),
                    false,
                    closes))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () ->
                assignment(
                    AssignmentKind.STANDARD,
                    AssignmentTargetType.STUDENTS,
                    null,
                    List.of(recipient),
                    List.of(),
                    false,
                    opens))
        .isInstanceOf(AssessmentPolicyException.class);
  }

  @Test
  void supplementaryNeedsScopeConfirmationAndExplicitTarget() {
    assertThat(
            assignment(
                    AssignmentKind.SUPPLEMENTARY,
                    AssignmentTargetType.STUDENTS,
                    null,
                    List.of(recipient),
                    List.of(concept),
                    true,
                    closes)
                .conceptsConfirmedBy())
        .isEqualTo(actor);
    assertThatThrownBy(
            () ->
                assignment(
                    AssignmentKind.SUPPLEMENTARY,
                    AssignmentTargetType.CLASSROOM,
                    null,
                    List.of(recipient),
                    List.of(concept),
                    true,
                    closes))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () ->
                assignment(
                    AssignmentKind.SUPPLEMENTARY,
                    AssignmentTargetType.STUDENTS,
                    null,
                    List.of(recipient),
                    List.of(),
                    true,
                    closes))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () ->
                assignment(
                    AssignmentKind.SUPPLEMENTARY,
                    AssignmentTargetType.STUDENTS,
                    null,
                    List.of(recipient),
                    List.of(concept),
                    false,
                    closes))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () ->
                assignment(
                    AssignmentKind.SUPPLEMENTARY,
                    AssignmentTargetType.STUDENTS,
                    null,
                    List.of(recipient),
                    List.of(concept, concept),
                    true,
                    closes))
        .isInstanceOf(AssessmentPolicyException.class);
  }

  @Test
  void replayMatchesRequestAndCollectionsAreImmutable() {
    AssessmentAssignment a =
        assignment(
            AssignmentKind.STANDARD,
            AssignmentTargetType.STUDENTS,
            null,
            List.of(recipient),
            List.of(),
            false,
            closes);
    assertThat(
            a.matchesRequest(
                assessment,
                publication,
                classroom,
                AssignmentKind.STANDARD,
                AssignmentTargetType.STUDENTS,
                null,
                opens,
                closes,
                List.of(recipient.enrollmentId()),
                List.of(),
                false))
        .isTrue();
    assertThat(
            a.matchesRequest(
                assessment,
                UUID.randomUUID(),
                classroom,
                AssignmentKind.STANDARD,
                AssignmentTargetType.STUDENTS,
                null,
                opens,
                closes,
                List.of(recipient.enrollmentId()),
                List.of(),
                false))
        .isFalse();
    assertThatThrownBy(() -> a.recipients().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }
}
