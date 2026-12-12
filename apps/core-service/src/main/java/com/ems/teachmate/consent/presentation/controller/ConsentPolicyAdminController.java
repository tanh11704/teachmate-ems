package com.ems.teachmate.consent.presentation.controller;

import com.ems.teachmate.consent.application.port.in.ProcessingPolicyAdministrationUseCase;
import com.ems.teachmate.consent.application.port.in.ProcessingPolicyAdministrationUseCase.Draft;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy.AgeGroupRule;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy.PurposeRule;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${teachmate.api.prefix}/consent/policies")
@PreAuthorize(
    "@tenantAuthorization.hasPermission(authentication, #tenant, 'SYSTEM_MANAGE') and "
        + "@tenantAuthorization.hasPermission(authentication, #tenant, 'CONSENT_POLICY_MANAGE')")
@RequiredArgsConstructor
public class ConsentPolicyAdminController {
  private final ProcessingPolicyAdministrationUseCase policies;

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public PolicyAdminView createConsentPolicyDraft(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody DraftRequest request) {
    return PolicyAdminView.from(policies.create(tenant, request.command()));
  }

  @PutMapping("/{id}")
  public PolicyAdminView updateConsentPolicyDraft(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID id,
      @Valid @RequestBody DraftRequest request) {
    return PolicyAdminView.from(policies.update(tenant, id, request.command()));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteConsentPolicyDraft(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID id) {
    policies.delete(tenant, id);
  }

  @PostMapping("/{id}/publish")
  public PolicyAdminView publishConsentPolicy(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID id,
      @Valid @RequestBody(required = false) PublishRequest request) {
    return PolicyAdminView.from(
        policies.publish(tenant, id, request == null ? null : request.approvalReference()));
  }

  public record PolicyAdminView(
      UUID id,
      String jurisdiction,
      int version,
      String status,
      Instant effectiveFrom,
      Instant effectiveTo,
      String approvalReference,
      List<AgeGroupView> ageGroups,
      List<PurposeView> purposes,
      UUID createdBy,
      UUID publishedBy,
      Instant publishedAt) {

    static PolicyAdminView from(ProcessingPolicy policy) {
      return new PolicyAdminView(
          policy.id(),
          policy.jurisdiction(),
          policy.version(),
          policy.status().name(),
          policy.effectiveFrom(),
          policy.effectiveTo(),
          policy.approvalReference(),
          policy.ageGroups().stream()
              .map(
                  group ->
                      new AgeGroupView(
                          group.code(), group.label(), group.requiresGuardianConsent()))
              .toList(),
          policy.purposes().stream()
              .map(
                  rule ->
                      new PurposeView(
                          rule.purpose().name(),
                          rule.basis().name(),
                          rule.consentTtlDays(),
                          rule.retentionNote()))
              .toList(),
          policy.createdBy(),
          policy.publishedBy(),
          policy.publishedAt());
    }

    public record AgeGroupView(String code, String label, boolean requiresGuardianConsent) {}

    public record PurposeView(
        String purpose, String basis, Integer consentTtlDays, String retentionNote) {}
  }

  record DraftRequest(
      String jurisdiction,
      int version,
      Instant effectiveFrom,
      Instant effectiveTo,
      @NotEmpty List<@NotNull @Valid AgeGroupRequest> ageGroups,
      @NotEmpty List<@NotNull PurposeRequest> purposes) {
    Draft command() {
      return new Draft(
          jurisdiction,
          version,
          effectiveFrom,
          effectiveTo,
          ageGroups.stream()
              .map(
                  group ->
                      new AgeGroupRule(
                          group.code(), group.label(), group.requiresGuardianConsent()))
              .toList(),
          purposes.stream()
              .map(
                  rule ->
                      new PurposeRule(
                          rule.purpose(),
                          rule.basis(),
                          rule.consentTtlDays(),
                          rule.retentionNote()))
              .toList());
    }
  }

  record AgeGroupRequest(String code, String label, @NotNull Boolean requiresGuardianConsent) {}

  record PurposeRequest(
      ProcessingPurpose purpose,
      ProcessingPolicy.Basis basis,
      Integer consentTtlDays,
      String retentionNote) {}

  record PublishRequest(String approvalReference) {}
}
