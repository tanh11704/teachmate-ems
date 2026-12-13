package com.ems.teachmate.telemetry.presentation.controller;

import com.ems.teachmate.telemetry.application.port.in.IngestTelemetryBatch.RawEvent;
import com.ems.teachmate.telemetry.presentation.exception.InvalidTelemetryBatch;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.util.List;

record TelemetryBatchRequest(Object events) {
  private static final int MAX_EVENTS = 100;

  @JsonAnySetter
  void rejectUnknownField(String name, Object value) {
    throw new IllegalArgumentException("Unexpected telemetry batch field");
  }

  List<RawEvent> rawEvents() {
    if (!(events instanceof List<?> list) || list.isEmpty() || list.size() > MAX_EVENTS) {
      throw new InvalidTelemetryBatch();
    }
    return list.stream().map(RawEvent::new).toList();
  }
}
