package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.questionbank.domain.model.QuestionImport;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class QuestionImportEvents {
  private final DomainEventPublisher events;

  public void requested(QuestionImport batch) {
    Instant now = Instant.now();
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "question-import.requested",
            1,
            batch.workspaceId(),
            batch.id(),
            now,
            now,
            "question-import-" + batch.id(),
            null,
            "core-service",
            Map.of(
                "importId",
                batch.id().toString(),
                "workspaceId",
                batch.workspaceId().toString(),
                "attempt",
                batch.attempts() + 1)));
  }
}
