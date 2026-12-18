package com.ems.teachmate.telemetry.presentation.controller;

import com.ems.teachmate.attempt.presentation.exception.AttemptAccessDeniedHandler;
import com.ems.teachmate.telemetry.application.port.in.IngestTelemetryBatch;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authorization.method.HandleAuthorizationDenied;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/telemetry")
@RequiredArgsConstructor
public class TelemetryController {
  private final IngestTelemetryBatch ingest;
  private final Clock clock;

  @PostMapping(path = "/batch", consumes = MediaType.APPLICATION_JSON_VALUE)
  @PreAuthorize(
      "@tenantAuthorization.isAccount(authentication, #tenant) and @attemptTakerAccess.canTake(#tenant)")
  @HandleAuthorizationDenied(handlerClass = AttemptAccessDeniedHandler.class)
  ResponseEntity<TelemetryIngestResponse> batch(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestBody TelemetryBatchRequest request) {
    Instant receivedAt = clock.instant();
    return ResponseEntity.status(HttpStatus.ACCEPTED)
        .body(TelemetryIngestResponse.from(ingest.ingest(tenant, request.rawEvents(), receivedAt)));
  }
}
