package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.domain.model.*;
import java.time.Instant;
import java.util.*;

public final class AssessmentAssignmentResponses {
  private AssessmentAssignmentResponses() {}

  public record Assignment(
      UUID id,
      UUID assessmentId,
      UUID publicationId,
      UUID classroomId,
      AssignmentKind kind,
      AssignmentTargetType targetType,
      String groupLabel,
      Instant opensAt,
      Instant closesAt,
      int recipientCount,
      List<AssessmentAssignment.Recipient> recipients,
      List<UUID> conceptIds,
      UUID conceptsConfirmedBy,
      Instant conceptsConfirmedAt,
      UUID assignedBy,
      Instant assignedAt,
      List<UUID> lateJoinerEnrollmentIds) {}

  public record AssignmentDiagnosticScopeResponse(
      UUID assignmentId,
      UUID assessmentId,
      UUID publicationId,
      UUID classroomId,
      int recipientCount,
      UUID conceptsConfirmedBy,
      Instant conceptsConfirmedAt,
      int questionCount,
      int outOfScopeQuestionCount,
      List<UUID> uncoveredConceptIds,
      List<ConceptCoverage> concepts) {}

  public record ConceptCoverage(
      UUID conceptId,
      String name,
      String subjectName,
      String chapterName,
      String lessonName,
      int questionCount) {}
}
