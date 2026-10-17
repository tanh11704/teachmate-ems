package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.port.in.AssessmentQueries;
import com.ems.teachmate.assessment.application.port.in.ConfigureAssessmentPolicy;
import com.ems.teachmate.assessment.application.port.in.PreviewAssessmentPolicy;
import com.ems.teachmate.assessment.application.query.PolicyPreview;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${teachmate.api.prefix}/assessments")
@RequiredArgsConstructor
public class AssessmentPolicyController {
  private final AssessmentQueries queries;
  private final ConfigureAssessmentPolicy configuration;
  private final PreviewAssessmentPolicy previews;
  private final AssessmentPolicyRequestMapper mapper;

  @GetMapping
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_READ')")
  List<Assessment> list(@RequestAttribute("tenantContext") TenantContext tenant) {
    return queries.list(tenant);
  }

  @GetMapping("/{assessmentId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_READ')")
  Assessment get(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID assessmentId) {
    return queries.get(tenant, assessmentId);
  }

  @PutMapping("/{assessmentId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  Assessment configure(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @Valid @RequestBody ConfigureRequest request) {
    return configuration.configure(
        tenant,
        assessmentId,
        request.title(),
        request.expectedVersion(),
        mapper.toConfigurationPolicy(request.policy()));
  }

  @PostMapping("/policy-previews")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  PolicyPreview preview(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody PolicyRequest request) {
    return previews.preview(tenant, mapper.toPolicy(request));
  }

  @GetMapping("/{assessmentId}/policy-versions/{version}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_READ')")
  PolicySnapshot snapshot(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable @Min(1) int version) {
    return queries.snapshot(tenant, assessmentId, version);
  }

  record ConfigureRequest(
      @NotBlank @Size(max = 160) String title,
      @NotNull @Min(0) Integer expectedVersion,
      @NotNull @Valid PolicyRequest policy) {}

  public record PolicyRequest(
      @NotNull @Min(1) @Max(604800) Integer durationSeconds,
      @NotNull @Min(1) @Max(100) Integer maxAttempts,
      @NotNull AssessmentPolicy.FeedbackMode feedbackMode,
      @NotNull Boolean shuffleQuestions,
      @NotNull Boolean shuffleAnswers,
      @NotNull Instant opensAt,
      @NotNull Instant closesAt,
      @NotNull @Min(0) @Max(604800) Integer reconnectGraceSeconds) {}
}
