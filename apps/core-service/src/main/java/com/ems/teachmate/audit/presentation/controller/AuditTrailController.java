package com.ems.teachmate.audit.presentation.controller;

import com.ems.teachmate.audit.application.port.in.AuditTrailQueryUseCase;
import com.ems.teachmate.audit.application.query.AuditTimelinePage;
import com.ems.teachmate.audit.application.query.AuditTimelineQuery;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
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
  private final AuditTrailQueryUseCase audit;
  private final AuditTimelineCursorCodec cursors;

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
}
