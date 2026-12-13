package com.ems.teachmate.events.application.port.out;

import com.ems.teachmate.events.DomainEventEnvelope;

public interface ExternalDomainEventPublisher {
  /** Append an event with an externally supplied ID. Returns false if that ID is already used. */
  boolean publishIfAbsent(DomainEventEnvelope event);
}
