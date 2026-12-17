package com.ems.teachmate.consent.presentation.controller;

import static com.ems.teachmate.consent.domain.exception.ConsentException.validation;

import com.ems.teachmate.consent.application.port.in.GuardianConsentUseCase;
import com.ems.teachmate.consent.application.port.in.GuardianConsentUseCase.*;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("${teachmate.api.prefix}/consent")
@RequiredArgsConstructor
public class GuardianConsentController {
  private static final String STUDENT =
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'GUARDIAN_LINK_REQUEST')";
  private static final String PARENT =
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'CHILD_CONSENT_MANAGE')";
  private final GuardianConsentUseCase consent;

  @GetMapping("/policies/current")
  @PreAuthorize(STUDENT + " or " + PARENT)
  public CurrentPolicy currentConsentPolicy(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(required = false) UUID studentId) {
    return consent.currentPolicy(tenant, studentId);
  }

  @GetMapping("/student")
  @PreAuthorize(STUDENT)
  public StudentView getStudentConsent(@RequestAttribute("tenantContext") TenantContext tenant) {
    return consent.student(tenant);
  }

  @PutMapping("/student/age-group")
  @PreAuthorize(STUDENT)
  public StudentView declareConsentAgeGroup(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody AgeGroupRequest request) {
    return consent.declareAgeGroup(tenant, request.policyId(), request.ageGroupCode());
  }

  @GetMapping("/children/{studentId}")
  @PreAuthorize(PARENT)
  public ChildView getChildConsent(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID studentId) {
    return consent.child(tenant, studentId);
  }

  @PostMapping("/children/{studentId}/grants")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize(PARENT)
  public List<GrantView> grantGuardianConsent(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID studentId,
      @RequestHeader("Idempotency-Key") String idempotencyKey,
      @Valid @RequestBody GrantRequest request) {
    return consent.grant(
        tenant,
        studentId,
        request.policyId(),
        request.selectedPurposes(),
        request.assertedRelationship(),
        idempotencyKey);
  }

  @PostMapping("/grants/{consentId}/withdraw")
  @PreAuthorize(PARENT)
  public GrantView withdrawGuardianConsent(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID consentId,
      @Valid @RequestBody(required = false) ReasonRequest request) {
    return consent.withdraw(tenant, consentId, request == null ? null : request.reason());
  }

  @PostMapping("/grants/{consentId}/disputes")
  @PreAuthorize(STUDENT + " or " + PARENT)
  public GrantView disputeGuardianConsent(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID consentId,
      @Valid @RequestBody(required = false) ReasonRequest request) {
    return consent.dispute(tenant, consentId, request == null ? null : request.reason());
  }

  record AgeGroupRequest(@NotNull UUID policyId, @NotBlank @Size(max = 64) String ageGroupCode) {}

  record GrantRequest(
      @NotNull UUID policyId, List<String> purposes, JsonNode relationshipAssertion) {
    List<ProcessingPurpose> selectedPurposes() {
      if (purposes == null) return List.of();
      return purposes.stream().map(GrantRequest::purpose).toList();
    }

    boolean assertedRelationship() {
      return relationshipAssertion != null
          && relationshipAssertion.isBoolean()
          && relationshipAssertion.asBoolean();
    }

    private static ProcessingPurpose purpose(String value) {
      if (value == null) throw validation("/purposes", "Mục đích xử lý dữ liệu không hợp lệ.");
      try {
        return ProcessingPurpose.valueOf(value);
      } catch (IllegalArgumentException e) {
        throw validation("/purposes", "Mục đích xử lý dữ liệu không hợp lệ.");
      }
    }
  }

  record ReasonRequest(@Size(max = 500) String reason) {}
}
