package com.ems.teachmate.events.infrastructure.outbox;

import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
class OutboxDomainEventPublisher implements DomainEventPublisher {
  private final JpaDomainEventOutboxRepository repository;
  private final ObjectMapper json;

  @Value("${teachmate.events.kafka.topic}")
  private String topic;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void publish(DomainEventEnvelope event) {
    try {
      repository.save(
          new DomainEventOutboxEntity(
              event.eventId(),
              topic,
              event.tenantId().toString(),
              event.eventType(),
              event.tenantId(),
              event.aggregateId(),
              json.writeValueAsString(event),
              event.occurredAt(),
              event.correlationId()));
    } catch (JacksonException exception) {
      throw new EventSerializationException(exception);
    }
  }
}
