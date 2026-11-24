package com.ems.teachmate.subscription.presentation.controller;

import com.ems.teachmate.subscription.application.port.in.EntitlementQueryUseCase;
import com.ems.teachmate.subscription.domain.model.EntitlementSource;
import com.ems.teachmate.subscription.domain.model.SubscriptionStatus;
import com.ems.teachmate.subscription.presentation.mapper.EntitlementMapper;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/subscription/entitlement")
public class EntitlementController {
  private final EntitlementQueryUseCase query;
  private final EntitlementMapper mapper;

  public EntitlementController(EntitlementQueryUseCase query, EntitlementMapper mapper) {
    this.query = query;
    this.mapper = mapper;
  }

  @GetMapping
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'SUBSCRIPTION_READ')")
  View current(@RequestAttribute("tenantContext") TenantContext tenant) {
    return mapper.view(query.current(tenant));
  }

  public record View(
      String planCode,
      String planName,
      int version,
      Instant effectiveFrom,
      EntitlementSource source,
      List<Feature> features,
      List<Quota> quotas,
      SubscriptionSummary subscription,
      Instant measuredAt) {}

  public record SubscriptionSummary(
      SubscriptionStatus status, SubscriptionStatus effectiveStatus, Instant termEndsAt) {}

  public record Feature(String code, String name, boolean granted) {}

  public record Quota(
      String code,
      String name,
      Integer limit,
      boolean unlimited,
      Long used,
      Instant measuredAt,
      String usageStatus) {}
}
