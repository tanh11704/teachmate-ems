package com.ems.teachmate.featureflag.presentation.controller;

import com.ems.teachmate.featureflag.application.command.*;
import com.ems.teachmate.featureflag.application.port.in.FeatureFlagAdministrationUseCase;
import com.ems.teachmate.featureflag.application.query.*;
import com.ems.teachmate.featureflag.domain.model.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${teachmate.api.prefix}/feature-flags")
@PreAuthorize("hasAuthority('PERMISSION_SYSTEM_MANAGE')")
public class FeatureFlagAdminController {
  private final FeatureFlagAdministrationUseCase service;
  private final FlagChangeCursorCodec cursors;

  public FeatureFlagAdminController(
      FeatureFlagAdministrationUseCase service, FlagChangeCursorCodec cursors) {
    this.service = service;
    this.cursors = cursors;
  }

  @GetMapping
  public List<Summary> list() {
    FlagEnvironment env = service.currentEnvironment();
    return service.list().stream()
        .map(
            f ->
                new Summary(
                    f.key().value(),
                    f.name(),
                    f.description(),
                    f.revision(),
                    env,
                    env != null && f.evaluate(env, null).enabled(),
                    f.rules().stream().filter(r -> r.tenantId() == null).count(),
                    f.rules().stream().filter(r -> r.tenantId() != null).count()))
        .toList();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public Detail create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateRequest r) {
    return detail(
        service.create(
            new CreateFeatureFlagCommand(
                new FlagKey(r.key()),
                r.name(),
                r.description(),
                r.reason(),
                UUID.fromString(jwt.getSubject()))));
  }

  @GetMapping("/{flagKey}")
  public Detail get(@PathVariable String flagKey) {
    return detail(service.get(new FlagKey(flagKey)));
  }

  @PutMapping("/{flagKey}/rules")
  public Detail setRule(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable String flagKey,
      @Valid @RequestBody RuleRequest r) {
    return detail(
        service.setRule(
            new SetFlagRuleCommand(
                new FlagKey(flagKey),
                r.expectedRevision(),
                FlagEnvironment.valueOf(r.environment()),
                r.tenantId(),
                FlagState.valueOf(r.state()),
                r.reason(),
                UUID.fromString(jwt.getSubject()))));
  }

  @GetMapping("/changes")
  public ChangePage changes(
      @RequestParam(required = false) String flagKey,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    FlagChangePage page =
        service.changes(
            flagKey == null ? null : new FlagKey(flagKey), limit, cursors.decode(cursor));
    return new ChangePage(
        page.items(), cursors.encode(page.nextCursor()), page.nextCursor() != null);
  }

  @GetMapping("/{flagKey}/evaluation")
  public FlagEvaluation evaluate(
      @PathVariable String flagKey, @RequestParam(required = false) UUID tenantId) {
    return service.evaluate(flagKey, tenantId);
  }

  private Detail detail(FeatureFlag f) {
    return new Detail(
        f.key().value(),
        f.name(),
        f.description(),
        f.revision(),
        service.currentEnvironment(),
        f.rules(),
        f.createdBy(),
        f.createdAt());
  }

  public record CreateRequest(
      @NotNull String key,
      @NotBlank @Size(max = 120) String name,
      @Size(max = 500) String description,
      @NotBlank @Size(max = 500) String reason) {}

  public record RuleRequest(
      @NotNull @Min(1) Integer expectedRevision,
      @NotNull @Pattern(regexp = "LOCAL|TEST|DEMO|PRODUCTION") String environment,
      UUID tenantId,
      @NotNull @Pattern(regexp = "ON|OFF|INHERIT") String state,
      @NotBlank @Size(max = 500) String reason) {}

  public record Summary(
      String key,
      String name,
      String description,
      int revision,
      FlagEnvironment currentEnvironment,
      boolean currentEnvironmentEnabled,
      long environmentRuleCount,
      long tenantRuleCount) {}

  public record Detail(
      String key,
      String name,
      String description,
      int revision,
      FlagEnvironment currentEnvironment,
      List<FlagRule> rules,
      UUID createdBy,
      Instant createdAt) {}

  public record ChangePage(List<FlagChangeView> items, String nextCursor, boolean hasMore) {}
}
