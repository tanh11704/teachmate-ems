package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.port.in.AssessmentBlueprints;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/assessments/{assessmentId}")
public class AssessmentBlueprintController {
  private final AssessmentBlueprints blueprints;

  @GetMapping("/blueprint")
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE') or @tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_REVIEW')")
  AssessmentBlueprintResponses.Blueprint get(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID assessmentId) {
    return AssessmentBlueprintResponses.from(blueprints.get(tenant, assessmentId));
  }

  @PutMapping("/blueprint")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  AssessmentBlueprintResponses.Blueprint save(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @Valid @RequestBody SaveRequest request) {
    List<BlueprintCell> cells = new ArrayList<>();
    for (int i = 0; i < request.cells().size(); i++) {
      CellRequest cell = request.cells().get(i);
      try {
        cells.add(new BlueprintCell(cell.conceptId(), cell.cognitiveLevel(), cell.questionCount()));
      } catch (AssessmentPolicyException exception) {
        throw new AssessmentPolicyException(
            exception.error(), "cells." + i + "." + exception.field());
      }
    }
    return AssessmentBlueprintResponses.from(
        blueprints
            .save(
                tenant,
                assessmentId,
                request.expectedBlueprintVersion(),
                request.pointsPerItem(),
                cells)
            .view());
  }

  @PutMapping("/blueprint-generations/{generationId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  ResponseEntity<AssessmentBlueprintResponses.Generation> generate(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID generationId,
      @Valid @RequestBody GenerateRequest request) {
    AssessmentBlueprints.GenerationResult result =
        blueprints.generate(
            tenant,
            assessmentId,
            generationId,
            request.blueprintVersion(),
            request.expectedItemsVersion(),
            request.seed());
    return ResponseEntity.status(result.created() ? 201 : 200)
        .body(AssessmentBlueprintResponses.generation(result.generation(), result.labels()));
  }

  record SaveRequest(
      @NotNull @Min(0) Integer expectedBlueprintVersion,
      @NotNull @DecimalMin("0.01") @DecimalMax("100") @Digits(integer = 3, fraction = 2)
          BigDecimal pointsPerItem,
      @NotNull @Size(min = 1, max = 50) List<@NotNull @Valid CellRequest> cells) {}

  record CellRequest(
      @NotNull UUID conceptId,
      @NotNull BlueprintLevel cognitiveLevel,
      @NotNull @Min(1) @Max(200) Integer questionCount) {}

  record GenerateRequest(
      @NotNull @Min(1) Integer blueprintVersion,
      @NotNull @Min(0) Integer expectedItemsVersion,
      @Min(0) @Max(9007199254740991L) Long seed) {}
}
