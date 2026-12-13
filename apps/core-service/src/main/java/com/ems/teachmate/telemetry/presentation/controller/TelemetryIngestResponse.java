package com.ems.teachmate.telemetry.presentation.controller;

import com.ems.teachmate.telemetry.application.port.in.IngestTelemetryBatch.Receipt;
import com.ems.teachmate.telemetry.domain.model.RejectionCode;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

record TelemetryIngestResponse(
    int accepted, int duplicates, int rejected, List<RejectedEvent> rejections) {
  static TelemetryIngestResponse from(Receipt receipt) {
    return new TelemetryIngestResponse(
        receipt.accepted(),
        receipt.duplicates(),
        receipt.rejected(),
        receipt.rejections().stream()
            .map(
                rejection ->
                    new RejectedEvent(
                        rejection.index(),
                        rejection.eventId(),
                        rejection.code(),
                        rejection.code().message()))
            .toList());
  }

  record RejectedEvent(
      int index,
      @JsonInclude(JsonInclude.Include.ALWAYS) UUID eventId,
      RejectionCode code,
      String message) {}
}
