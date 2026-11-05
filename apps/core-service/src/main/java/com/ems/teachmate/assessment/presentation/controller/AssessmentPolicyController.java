package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.port.in.AssessmentQueries;
import com.ems.teachmate.assessment.application.port.in.ConfigureAssessmentPolicy;
import com.ems.teachmate.assessment.application.port.in.ConfigureAssessmentPolicy.Outcome;
import com.ems.teachmate.assessment.application.port.in.PreviewAssessmentPolicy;
import com.ems.teachmate.assessment.application.query.AssessmentPage;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.assessment.domain.model.RepetitionPolicy;
import com.ems.teachmate.assessment.presentation.controller.AssessmentPolicyResponses.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${teachmate.api.prefix}/assessments")
@RequiredArgsConstructor
public class AssessmentPolicyController {
  private static final String CONFIGURATION_READ =
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')"
          + " or @tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_REVIEW')";

  private final AssessmentQueries queries;
  private final ConfigureAssessmentPolicy configuration;
  private final PreviewAssessmentPolicy previews;
  private final AssessmentPolicyRequestMapper mapper;
  private final AssessmentPolicyResponseMapper responses;
  private final AssessmentCursorCodec cursors;

  @GetMapping
  @PreAuthorize(CONFIGURATION_READ)
  AssessmentPageResponse list(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
      @RequestParam(required = false) String cursor) {
    AssessmentPage page = queries.list(tenant, limit, cursors.decode(cursor));
    return new AssessmentPageResponse(
        responses.toResponses(page.items()),
        cursors.encode(page.nextCursor()),
        page.nextCursor() != null);
  }

  @GetMapping("/{assessmentId}")
  @PreAuthorize(CONFIGURATION_READ)
  AssessmentResponse get(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID assessmentId) {
    return responses.toResponse(queries.get(tenant, assessmentId));
  }

  @PutMapping("/{assessmentId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  ResponseEntity<ConfiguredAssessmentResponse> configure(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @Valid @RequestBody ConfigureRequest request) {
    ConfigureAssessmentPolicy.Result result =
        configuration.configure(
            tenant,
            assessmentId,
            request.title(),
            request.type(),
            request.expectedVersion(),
            mapper.toConfigurationPolicy(request.policy()));
    HttpStatus status = result.outcome() == Outcome.CREATED ? HttpStatus.CREATED : HttpStatus.OK;
    return ResponseEntity.status(status).body(responses.toResponse(result));
  }

  @PostMapping("/policy-previews")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  PolicyPreviewResponse preview(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @Valid @RequestBody PolicyRequest request) {
    return responses.toResponse(previews.preview(tenant, mapper.toPolicy(request)));
  }

  @GetMapping("/{assessmentId}/policy-versions/{version}")
  @PreAuthorize(CONFIGURATION_READ)
  PolicySnapshotResponse snapshot(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable @Min(1) int version) {
    return responses.toResponse(queries.snapshot(tenant, assessmentId, version));
  }

  record ConfigureRequest(
      @NotBlank @Size(max = 160) String title,
      @NotNull AssessmentType type,
      @NotNull @Min(0) Integer expectedVersion,
      @NotNull @Valid PolicyRequest policy) {}

  public record PolicyRequest(
      @NotNull @Min(0) @Max(604800) Integer durationSeconds,
      @NotNull @Min(1) @Max(100) Integer maxAttempts,
      @NotNull AssessmentPolicy.FeedbackReleaseMode feedbackReleaseMode,
      @NotNull AssessmentPolicy.FeedbackDetailLevel feedbackDetailLevel,
      @NotNull Boolean shuffleQuestions,
      @NotNull Boolean shuffleAnswers,
      @NotNull Instant opensAt,
      @NotNull Instant closesAt,
      @NotNull @Min(0) @Max(604800) Integer reconnectGraceSeconds,
      @Valid RepetitionRequest repetition) {}

  public record RepetitionRequest(
      @NotNull RepetitionPolicy.RepetitionMode mode,
      @Min(1) @Max(99) Integer unseenPercent,
      @Min(0) @Max(365) Integer minReuseIntervalDays,
      @Min(1) @Max(100) Integer maxExposuresPerStudent) {}
}
