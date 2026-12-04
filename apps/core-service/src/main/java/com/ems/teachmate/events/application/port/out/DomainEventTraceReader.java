package com.ems.teachmate.events.application.port.out;

import java.util.List;

public interface DomainEventTraceReader {
  List<DomainEventTrace> find(DomainEventTraceQuery query);
}
