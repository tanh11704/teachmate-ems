package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AssessmentAssignedEvents {
  private final DomainEventPublisher events;

  public void publish(TenantContext tenant, AssessmentAssignment a) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("assessmentId", a.assessmentId().toString());
    payload.put("publicationId", a.publicationId().toString());
    payload.put("classroomId", a.classroomId().toString());
    payload.put("kind", a.kind().toString());
    payload.put("targetType", a.targetType().toString());
    payload.put("opensAt", a.opensAt().toString());
    payload.put("closesAt", a.closesAt().toString());
    payload.put("assignedBy", a.assignedBy().toString());
    payload.put("assignedAt", a.assignedAt().toString());
    payload.put("assignmentId", a.id().toString());
    payload.put("recipientCount", a.recipientCount());
    if (a.kind() == AssignmentKind.SUPPLEMENTARY)
      payload.put("conceptIds", a.conceptIds().stream().map(UUID::toString).toList());
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "assessment.assigned",
            1,
            tenant.tenantId(),
            a.assessmentId(),
            a.assignedAt(),
            a.assignedAt(),
            tenant.correlationId(),
            null,
            "core-service",
            payload));
  }
}
