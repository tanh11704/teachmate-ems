package com.ems.teachmate.assessment.application.port.in;

import com.ems.teachmate.assessment.application.query.AssignmentView;
import com.ems.teachmate.assessment.application.query.DiagnosticScopeView;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;

public interface AssignAssessment {
  record AssignCommand(
      UUID publicationId,
      UUID classroomId,
      AssignmentTargetType targetType,
      List<UUID> enrollmentIds,
      String groupLabel,
      Instant opensAt,
      Instant closesAt,
      AssignmentKind kind,
      List<UUID> conceptIds,
      boolean conceptsConfirmed) {
    public AssignCommand {
      opensAt = opensAt == null ? null : opensAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
      closesAt =
          closesAt == null ? null : closesAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
      enrollmentIds = enrollmentIds == null ? List.of() : List.copyOf(enrollmentIds);
      conceptIds = conceptIds == null ? List.of() : List.copyOf(conceptIds);
    }
  }

  record Result(AssessmentAssignment assignment, boolean created) {}

  Result assign(TenantContext tenant, UUID assessmentId, UUID assignmentId, AssignCommand command);

  List<AssignmentView> list(TenantContext tenant, UUID assessmentId);

  AssignmentView get(TenantContext tenant, UUID assessmentId, UUID assignmentId);

  DiagnosticScopeView diagnosticScope(TenantContext tenant, UUID assessmentId, UUID assignmentId);
}
