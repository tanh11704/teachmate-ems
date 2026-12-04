package com.ems.teachmate.moderation.presentation.controller;

import com.ems.teachmate.moderation.application.command.DecideCaseCommand;
import com.ems.teachmate.moderation.application.command.ResolveAppealCommand;
import com.ems.teachmate.moderation.application.port.in.AppealUseCase;
import com.ems.teachmate.moderation.application.port.in.ModerationQueueUseCase;
import com.ems.teachmate.moderation.application.query.ModerationViews.*;
import com.ems.teachmate.moderation.domain.exception.InvalidModerationRequestException;
import com.ems.teachmate.moderation.domain.model.*;
import com.ems.teachmate.observability.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("${teachmate.api.prefix}/admin/moderation")
@PreAuthorize(
    "hasAuthority('PERMISSION_MODERATION_MANAGE') and @moderationAuthorization.isModerator(authentication)")
public class ModerationAdminController {
  private final ModerationQueueUseCase queue;
  private final AppealUseCase appeals;
  private final ModerationCursorCodec cursors;

  public ModerationAdminController(
      ModerationQueueUseCase queue, AppealUseCase appeals, ModerationCursorCodec cursors) {
    this.queue = queue;
    this.appeals = appeals;
    this.cursors = cursors;
  }

  @GetMapping("/cases")
  PageResponse<CaseItem> listModerationCases(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) CaseStatus status,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    return page(queue.listCases(actor(jwt), status, limit, cursors.decode(cursor)));
  }

  @GetMapping("/cases/{caseId}")
  CaseDetail getModerationCase(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID caseId) {
    return queue.caseDetail(actor(jwt), caseId);
  }

  @PostMapping("/cases/{caseId}/decisions")
  Decision decideModerationCase(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID caseId,
      @RequestBody DecisionRequest body,
      HttpServletRequest request) {
    return queue.decide(
        new DecideCaseCommand(
            actor(jwt),
            caseId,
            body.action(),
            body.reason(),
            body.version(),
            correlation(request)));
  }

  @GetMapping("/appeals")
  PageResponse<AdminAppeal> listModerationAppeals(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) AppealStatus status,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    return page(appeals.listAppeals(actor(jwt), status, limit, cursors.decode(cursor)));
  }

  @PostMapping("/appeals/{appealId}/resolution")
  AdminAppeal resolveModerationAppeal(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID appealId,
      @RequestBody ResolutionRequest body,
      HttpServletRequest request) {
    return appeals.resolveAppeal(
        new ResolveAppealCommand(
            actor(jwt), appealId, body.outcome(), body.reason(), correlation(request)));
  }

  private <T> PageResponse<T> page(Page<T> page) {
    return new PageResponse<>(page.items(), cursors.encode(page.next()), page.next() != null);
  }

  private static UUID actor(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }

  private static String correlation(HttpServletRequest request) {
    return (String) request.getAttribute(CorrelationIdFilter.ATTRIBUTE);
  }

  record DecisionRequest(ModerationAction action, String reason, JsonNode expectedVersion) {
    Integer version() {
      if (expectedVersion == null || expectedVersion.isNull()) {
        return null;
      }
      if (!expectedVersion.isIntegralNumber() || !expectedVersion.canConvertToInt()) {
        throw new InvalidModerationRequestException(
            "/expectedVersion", "Phiên bản hồ sơ phải là số nguyên hợp lệ.");
      }
      return expectedVersion.intValue();
    }
  }

  record ResolutionRequest(AppealOutcome outcome, String reason) {}

  record PageResponse<T>(List<T> items, String nextCursor, boolean hasMore) {}
}
