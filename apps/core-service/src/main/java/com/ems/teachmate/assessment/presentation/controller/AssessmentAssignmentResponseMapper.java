package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.query.ConceptLabel;
import com.ems.teachmate.assessment.application.query.DiagnosticScopeView;
import com.ems.teachmate.assessment.domain.model.AssessmentAssignment;
import com.ems.teachmate.assessment.domain.model.DiagnosticScopeCoverage;
import java.util.*;
import org.mapstruct.*;

@Mapper(componentModel = "spring")
public interface AssessmentAssignmentResponseMapper {
  @Mapping(target = "recipientCount", expression = "java(a.recipientCount())")
  AssessmentAssignmentResponses.Assignment assignment(
      AssessmentAssignment a, List<UUID> lateJoinerEnrollmentIds);

  default AssessmentAssignmentResponses.AssignmentDiagnosticScopeResponse diagnosticScope(
      DiagnosticScopeView view) {
    AssessmentAssignment assignment = view.assignment();
    DiagnosticScopeCoverage coverage = view.coverage();
    List<AssessmentAssignmentResponses.ConceptCoverage> concepts =
        assignment.conceptIds().stream().map(id -> conceptCoverage(view, id)).toList();
    return new AssessmentAssignmentResponses.AssignmentDiagnosticScopeResponse(
        assignment.id(),
        assignment.assessmentId(),
        assignment.publicationId(),
        assignment.classroomId(),
        assignment.recipientCount(),
        assignment.conceptsConfirmedBy(),
        assignment.conceptsConfirmedAt(),
        coverage.questionCount(),
        coverage.outOfScopeQuestionCount(),
        coverage.uncoveredConceptIds(),
        concepts);
  }

  private AssessmentAssignmentResponses.ConceptCoverage conceptCoverage(
      DiagnosticScopeView view, UUID id) {
    ConceptLabel label = view.labels().get(id);
    int questionCount = view.coverage().questionCountByConcept().get(id);
    if (label == null)
      return new AssessmentAssignmentResponses.ConceptCoverage(
          id, null, null, null, null, questionCount);
    return new AssessmentAssignmentResponses.ConceptCoverage(
        id,
        label.name(),
        label.subjectName(),
        label.chapterName(),
        label.lessonName(),
        questionCount);
  }
}
