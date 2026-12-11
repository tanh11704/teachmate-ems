package com.ems.teachmate.audit.presentation.controller;

import com.ems.teachmate.audit.application.port.in.AuditTrailQueryUseCase;
import com.ems.teachmate.audit.application.query.AuditTimelinePage;
import com.ems.teachmate.audit.application.query.AuditTimelineQuery;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/admin/audit-trail")
@PreAuthorize(
    "hasAuthority('PERMISSION_SYSTEM_MANAGE') and @platformAdminAuthorization.isPlatformAdmin(authentication)")
public class AuditTrailController {
  private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);
  private static final DateTimeFormatter EXPORT_TIME =
      DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC);

  private final AuditTrailQueryUseCase audit;
  private final AuditTimelineCursorCodec cursors;
  private final AuditTrailCsvWriter csv;
  private final Clock clock;

  @GetMapping
  AuditTimelineResponse timeline(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String correlationId,
      @RequestParam(required = false) String targetId,
      @RequestParam(required = false) UUID tenantId,
      @RequestParam(required = false) UUID actorId,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @RequestParam(defaultValue = "50") int limit,
      @RequestParam(required = false) String cursor) {
    AuditTimelinePage page =
        audit.timeline(
            new AuditTimelineQuery(
                UUID.fromString(jwt.getSubject()),
                correlationId,
                targetId,
                tenantId,
                actorId,
                from,
                to,
                cursors.decode(cursor),
                limit));
    return AuditTimelineResponse.from(page, cursors.encode(page.next()));
  }

  @GetMapping("/export")
  ResponseEntity<ByteArrayResource> export(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) String correlationId,
      @RequestParam(required = false) String targetId,
      @RequestParam(required = false) UUID tenantId,
      @RequestParam(required = false) UUID actorId,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to) {
    AuditTimelineQuery query =
        new AuditTimelineQuery(
            UUID.fromString(jwt.getSubject()),
            correlationId,
            targetId,
            tenantId,
            actorId,
            from,
            to,
            null,
            0);
    byte[] body = csv.write(audit.export(query));
    String filename = "audit-trail-" + EXPORT_TIME.format(clock.instant()) + ".csv";
    return ResponseEntity.ok()
        .contentType(CSV)
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment().filename(filename).build().toString())
        .cacheControl(CacheControl.noStore())
        .body(new ByteArrayResource(body));
  }
}
