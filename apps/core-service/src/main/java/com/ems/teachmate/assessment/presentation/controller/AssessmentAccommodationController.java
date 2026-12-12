package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.port.in.AssessmentAccommodations;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.AssessmentAccommodationRevision;
import com.ems.teachmate.tenancy.domain.TenantContext;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequiredArgsConstructor
@RequestMapping(
    "${teachmate.api.prefix}/assessments/{assessmentId}/assignments/{assignmentId}/recipients/{studentId}/accommodation")
@PreAuthorize(
    "@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')"
        + " and @tenantAuthorization.hasPermission(authentication, #tenant, 'CLASSROOM_MANAGE')")
public class AssessmentAccommodationController {
  private final AssessmentAccommodations accommodations;

  @GetMapping
  Accommodation getAccommodation(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId,
      @PathVariable UUID studentId) {
    return accommodations
        .get(tenant, assessmentId, assignmentId, studentId)
        .map(Accommodation::from)
        .orElseGet(() -> new Accommodation(null, 0, 0, null, null, null));
  }

  @PutMapping
  Accommodation configureAccommodation(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID assignmentId,
      @PathVariable UUID studentId,
      @RequestBody ConfigureRequest request) {
    return Accommodation.from(
        accommodations.configure(
            tenant,
            assessmentId,
            assignmentId,
            studentId,
            request.seconds(),
            request.reasonText()));
  }

  record ConfigureRequest(JsonNode extraTimeSeconds, JsonNode reason) {
    @JsonAnySetter
    void rejectUnknownField(String name, JsonNode value) {
      throw new IllegalArgumentException("Unexpected accommodation field");
    }

    int seconds() {
      if (extraTimeSeconds == null
          || !extraTimeSeconds.isIntegralNumber()
          || !extraTimeSeconds.canConvertToInt()) throw invalid("extraTimeSeconds");
      return extraTimeSeconds.intValue();
    }

    String reasonText() {
      if (reason == null || !reason.isString()) throw invalid("reason");
      return reason.asString();
    }

    private static AssessmentPolicyException invalid(String field) {
      return new AssessmentPolicyException(
          AssessmentPolicyError.INVALID_ASSIGNMENT_ACCOMMODATION, field);
    }
  }

  @JsonInclude(JsonInclude.Include.ALWAYS)
  record Accommodation(
      UUID accommodationId,
      int previousExtraTimeSeconds,
      int extraTimeSeconds,
      String reason,
      UUID configuredBy,
      Instant configuredAt) {
    static Accommodation from(AssessmentAccommodationRevision revision) {
      return new Accommodation(
          revision.id(),
          revision.previousExtraTimeSeconds(),
          revision.extraTimeSeconds(),
          revision.reason(),
          revision.configuredBy(),
          revision.configuredAt());
    }
  }
}
