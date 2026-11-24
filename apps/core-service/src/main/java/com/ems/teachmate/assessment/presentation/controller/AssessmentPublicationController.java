package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.port.in.PublishAssessment;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/assessments/{assessmentId}")
public class AssessmentPublicationController {
  private static final String READ =
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE') or @tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_REVIEW')";
  private final PublishAssessment publications;
  private final AssessmentPublicationResponseMapper mapper;

  @GetMapping("/publication-readiness")
  @PreAuthorize(READ)
  AssessmentPublicationResponses.Readiness readiness(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID assessmentId) {
    return mapper.readiness(publications.readiness(tenant, assessmentId));
  }

  @PutMapping("/publications/{publicationId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  ResponseEntity<AssessmentPublicationResponses.Publication> publish(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID publicationId,
      @Valid @RequestBody PublishRequest request) {
    PublishAssessment.Result result =
        publications.publish(
            tenant,
            assessmentId,
            publicationId,
            request.expectedPolicyVersion(),
            request.expectedItemsVersion());
    return ResponseEntity.status(result.created() ? 201 : 200)
        .body(mapper.publication(result.publication()));
  }

  @GetMapping("/publications/{publicationId}")
  @PreAuthorize(READ)
  AssessmentPublicationResponses.Publication get(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID publicationId) {
    return mapper.publication(publications.get(tenant, assessmentId, publicationId));
  }

  record PublishRequest(
      @NotNull @Min(1) Integer expectedPolicyVersion,
      @NotNull @Min(1) Integer expectedItemsVersion) {}
}
