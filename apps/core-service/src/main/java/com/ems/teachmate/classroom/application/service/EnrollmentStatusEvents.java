package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.domain.model.EnrollmentStatus;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class EnrollmentStatusEvents {
  private final DomainEventPublisher events;

  void publish(
      TenantContext tenant, Enrollment enrollment, EnrollmentStatus previous, Instant now) {
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "classroom.enrollment.status.changed",
            2,
            tenant.tenantId(),
            enrollment.id(),
            now,
            now,
            tenant.correlationId(),
            null,
            "core-service",
            Map.of(
                "enrollmentId",
                enrollment.id().toString(),
                "classroomId",
                enrollment.classroomId().toString(),
                "studentId",
                enrollment.studentId().toString(),
                "previousStatus",
                previous.name(),
                "status",
                enrollment.status().name(),
                "changedBy",
                tenant.accountId().toString(),
                "changedAt",
                enrollment.statusChangedAt().toString())));
  }
}
