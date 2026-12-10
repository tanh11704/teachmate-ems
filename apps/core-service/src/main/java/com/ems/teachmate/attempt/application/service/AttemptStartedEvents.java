package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AttemptStartedEvents {
  private final DomainEventPublisher events;

  public void publish(TenantContext tenant, Attempt attempt) {
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "attempt.started",
            1,
            attempt.workspaceId(),
            attempt.id(),
            attempt.startedAt(),
            attempt.startedAt(),
            tenant.correlationId(),
            null,
            "core-service",
            Map.of(
                "attemptId", attempt.id().toString(),
                "studentId", attempt.studentId().toString(),
                "assessmentId", attempt.assessmentId().toString(),
                "startedAt", attempt.startedAt().toString(),
                "assignmentId", attempt.assignmentId().toString(),
                "publicationId", attempt.publicationId().toString(),
                "policyVersion", attempt.policyVersion(),
                "attemptNumber", attempt.attemptNumber(),
                "deadline", attempt.deadline().toString())));
  }
}
