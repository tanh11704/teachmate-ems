package com.ems.teachmate.events.infrastructure.outbox;

import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.events.application.port.out.ExternalDomainEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
class OutboxDomainEventPublisher implements DomainEventPublisher, ExternalDomainEventPublisher {
  private final JpaDomainEventOutboxRepository repository;
  private final ObjectMapper json;

  @Value("${teachmate.events.kafka.topic}")
  private String topic;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void publish(DomainEventEnvelope event) {
    repository.save(
        new DomainEventOutboxEntity(
            event.eventId(),
            topic,
            event.tenantId().toString(),
            event.eventType(),
            event.tenantId(),
            event.aggregateId(),
            serialize(event),
            event.occurredAt(),
            event.correlationId()));
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public boolean publishIfAbsent(DomainEventEnvelope event) {
    return repository.insertIfAbsent(
            event.eventId(),
            topic,
            event.tenantId().toString(),
            event.eventType(),
            event.tenantId(),
            event.aggregateId(),
            serialize(event),
            event.occurredAt(),
            event.correlationId())
        == 1;
  }

  private String serialize(DomainEventEnvelope event) {
    try {
      return json.writeValueAsString(event);
    } catch (JacksonException exception) {
      throw new EventSerializationException(exception);
    }
  }
}
