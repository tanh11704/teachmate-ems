package com.ems.teachmate.subscription.presentation.controller;

import com.ems.teachmate.subscription.application.command.*;
import com.ems.teachmate.subscription.application.port.in.PlanAdministrationUseCase;
import com.ems.teachmate.subscription.application.query.PlanChangeView;
import com.ems.teachmate.subscription.domain.model.*;
import com.ems.teachmate.subscription.presentation.mapper.PlanAdminMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${teachmate.api.prefix}/subscription")
@PreAuthorize("hasAuthority('PERMISSION_SYSTEM_MANAGE')")
public class PlanAdminController {
  private final PlanAdministrationUseCase service;
  private final PlanAdminMapper mapper;
  private final PlanChangeCursorCodec cursors;
  private final Clock clock;

  public PlanAdminController(
      PlanAdministrationUseCase service,
      PlanAdminMapper mapper,
      PlanChangeCursorCodec cursors,
      Clock clock) {
    this.service = service;
    this.mapper = mapper;
    this.cursors = cursors;
    this.clock = clock;
  }

  @GetMapping("/catalog")
  Catalog catalog() {
    return new Catalog(
        Arrays.stream(FeatureCode.values())
            .map(c -> new CatalogEntry(c.name(), c.displayName()))
            .toList(),
        Arrays.stream(QuotaCode.values())
            .map(c -> new CatalogEntry(c.name(), c.displayName()))
            .toList());
  }

  @GetMapping("/plans")
  List<Summary> plans() {
    return service.summaries().stream().map(mapper::summary).toList();
  }

  @GetMapping("/plans/{planCode}")
  Detail plan(@PathVariable String planCode) {
    return detail(service.plan(new PlanCode(planCode)));
  }

  @PostMapping("/plans")
  @ResponseStatus(HttpStatus.CREATED)
  Detail create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateRequest request) {
    return detail(service.createPlan(mapper.create(request, UUID.fromString(jwt.getSubject()))));
  }

  @PostMapping("/plans/{planCode}/versions")
  @ResponseStatus(HttpStatus.CREATED)
  Detail schedule(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable String planCode,
      @Valid @RequestBody VersionRequest request) {
    return detail(
        service.scheduleVersion(
            mapper.schedule(request, planCode, UUID.fromString(jwt.getSubject()))));
  }

  @GetMapping("/default-plans")
  List<DefaultPlan> defaults() {
    return service.defaults().entrySet().stream()
        .map(e -> new DefaultPlan(e.getKey(), e.getValue().value()))
        .toList();
  }

  @PutMapping("/default-plans/{subscriberKind}")
  DefaultPlan assign(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable SubscriberKind subscriberKind,
      @Valid @RequestBody DefaultRequest request) {
    service.assignDefault(
        new AssignDefaultPlanCommand(
            subscriberKind, new PlanCode(request.planCode()), UUID.fromString(jwt.getSubject())));
    return new DefaultPlan(subscriberKind, request.planCode());
  }

  @GetMapping("/plan-changes")
  ChangePage changes(
      @RequestParam(required = false) String planCode,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    com.ems.teachmate.subscription.application.query.PlanChangePage page =
        service.changes(
            planCode == null ? null : new PlanCode(planCode), limit, cursors.decode(cursor));
    return new ChangePage(
        page.items(), cursors.encode(page.nextCursor()), page.nextCursor() != null);
  }

  private Detail detail(Plan plan) {
    return mapper.detail(plan, service.defaults(), clock.instant());
  }

  public record CreateRequest(
      @NotNull String code,
      @NotBlank @Size(max = 120) String name,
      @NotNull @Pattern(regexp = "TEACHER|CENTER|ENTERPRISE") String audience,
      @NotNull @Valid TermsInput terms,
      Instant effectiveFrom,
      @NotBlank @Size(max = 500) String changeNote) {}

  public record VersionRequest(
      @NotNull @Min(1) Integer expectedLatestVersion,
      @NotNull @Valid TermsInput terms,
      Instant effectiveFrom,
      @NotBlank @Size(max = 500) String changeNote) {}

  public record DefaultRequest(@NotNull String planCode) {}

  public record TermsInput(
      @NotNull Set<@NotNull String> features, @NotNull List<@NotNull @Valid QuotaInput> quotas) {}

  public record QuotaInput(
      @NotNull String code, @Min(0) Integer limit, @NotNull Boolean unlimited) {}

  public record CatalogEntry(String code, String name) {}

  public record Catalog(List<CatalogEntry> features, List<CatalogEntry> quotas) {}

  public record Summary(
      String code,
      String name,
      PlanAudience audience,
      Integer currentVersion,
      int latestVersion,
      Set<SubscriberKind> isDefaultFor) {}

  public record Detail(
      String code,
      String name,
      PlanAudience audience,
      Integer currentVersion,
      int latestVersion,
      Set<SubscriberKind> isDefaultFor,
      List<Version> versions) {}

  public record Version(
      int version,
      Instant effectiveFrom,
      String status,
      Terms terms,
      String changeNote,
      UUID createdBy,
      Instant createdAt) {}

  public record Terms(Set<FeatureCode> features, List<Quota> quotas) {}

  public record Quota(QuotaCode code, Integer limit, boolean unlimited) {}

  public record DefaultPlan(SubscriberKind subscriberKind, String planCode) {}

  public record ChangePage(List<PlanChangeView> items, String nextCursor, boolean hasMore) {}
}
