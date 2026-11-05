package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class EnrollmentCreatedEvents {
  private final DomainEventPublisher events;
  private final Clock clock;

  public void publish(UUID workspaceId, Enrollment created, String correlationId) {
    Instant now = clock.instant();
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "classroom.enrollment.created",
            1,
            workspaceId,
            created.id(),
            now,
            now,
            correlationId,
            null,
            "core-service",
            Map.of(
                "enrollmentId",
                created.id().toString(),
                "classroomId",
                created.classroomId().toString(),
                "studentId",
                created.studentId().toString(),
                "status",
                created.status().name(),
                "joinedAt",
                created.joinedAt().toString())));
  }
}
