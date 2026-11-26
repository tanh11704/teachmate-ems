package com.ems.teachmate.assessment.domain.exception;

import com.ems.teachmate.assessment.domain.model.*;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

public class AssignmentRecipientsException extends AssessmentPolicyException {
  private final List<String> fields;
  private final List<UUID> duplicateEnrollmentIds;

  public AssignmentRecipientsException(AssessmentPolicyError error, List<String> fields) {
    this(error, fields, List.of());
  }

  private AssignmentRecipientsException(
      AssessmentPolicyError error, List<String> fields, List<UUID> duplicates) {
    super(error, null);
    this.fields = List.copyOf(fields);
    this.duplicateEnrollmentIds = List.copyOf(duplicates);
  }

  public List<UUID> duplicateEnrollmentIds() {
    return duplicateEnrollmentIds;
  }

  public static AssignmentRecipientsException duplicate(
      AssignmentTargetType target,
      List<AssessmentAssignment.Recipient> recipients,
      Set<UUID> studentIds) {
    List<Integer> indexes =
        IntStream.range(0, recipients.size())
            .filter(i -> studentIds.contains(recipients.get(i).studentId()))
            .boxed()
            .toList();
    return new AssignmentRecipientsException(
        AssessmentPolicyError.ASSIGNMENT_DUPLICATE_RECIPIENT,
        target == AssignmentTargetType.CLASSROOM
            ? List.of("classroomId")
            : indexes.stream().map(i -> "enrollmentIds/" + i).toList(),
        indexes.stream().map(i -> recipients.get(i).enrollmentId()).toList());
  }

  @Override
  public List<String> fields() {
    return fields;
  }
}
