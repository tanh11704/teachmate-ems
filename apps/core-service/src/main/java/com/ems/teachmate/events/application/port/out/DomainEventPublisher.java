package com.ems.teachmate.events.application.port.out;

import com.ems.teachmate.events.DomainEventEnvelope;

public interface DomainEventPublisher {
  void publish(DomainEventEnvelope event);
}
