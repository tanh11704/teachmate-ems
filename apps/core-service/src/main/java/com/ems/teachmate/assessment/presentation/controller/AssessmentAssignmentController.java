package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.port.in.AssignAssessment;
import com.ems.teachmate.assessment.application.query.AssignmentView;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/assessments/{assessmentId}")
public class AssessmentAssignmentController {
  private static final String READ =
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE') or @tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_REVIEW')";
  private final AssignAssessment assignments;
  private final AssessmentAssignmentResponseMapper mapper;

  @PutMapping("/assignments/{assignmentId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  ResponseEntity<AssessmentAssignmentResponses.Assignment> assign(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId,
      @Valid @RequestBody AssignRequest request) {
    AssignAssessment.Result result =
        assignments.assign(tenant, assessmentId, assignmentId, request.command());
    return ResponseEntity.status(result.created() ? 201 : 200)
        .body(mapper.assignment(result.assignment(), List.of()));
  }

  @GetMapping("/assignments")
  @PreAuthorize(READ)
  List<AssessmentAssignmentResponses.Assignment> list(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID assessmentId) {
    return assignments.list(tenant, assessmentId).stream().map(this::response).toList();
  }

  @GetMapping("/assignments/{assignmentId}")
  @PreAuthorize(READ)
  AssessmentAssignmentResponses.Assignment get(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId) {
    return response(assignments.get(tenant, assessmentId, assignmentId));
  }

  @GetMapping("/assignments/{assignmentId}/diagnostic-scope")
  @PreAuthorize(READ)
  AssessmentAssignmentResponses.AssignmentDiagnosticScopeResponse diagnosticScope(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId) {
    return mapper.diagnosticScope(assignments.diagnosticScope(tenant, assessmentId, assignmentId));
  }

  private AssessmentAssignmentResponses.Assignment response(AssignmentView view) {
    return mapper.assignment(view.assignment(), view.lateJoinerEnrollmentIds());
  }

  record AssignRequest(
      @NotNull UUID publicationId,
      @NotNull UUID classroomId,
      @NotNull AssignmentTargetType targetType,
      @Size(max = 500) List<@NotNull UUID> enrollmentIds,
      @Size(max = 80) String groupLabel,
      @NotNull OffsetDateTime opensAt,
      @NotNull OffsetDateTime closesAt,
      AssignmentKind kind,
      @Size(max = 100) List<@NotNull UUID> conceptIds,
      Boolean conceptsConfirmed) {
    AssignAssessment.AssignCommand command() {
      return new AssignAssessment.AssignCommand(
          publicationId,
          classroomId,
          targetType,
          enrollmentIds,
          groupLabel,
          opensAt.toInstant(),
          closesAt.toInstant(),
          kind == null ? AssignmentKind.STANDARD : kind,
          conceptIds,
          Boolean.TRUE.equals(conceptsConfirmed));
    }
  }
}
