package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.port.in.ComposeAssessment;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.AssessmentItem;
import com.ems.teachmate.assessment.presentation.controller.AssessmentItemsResponses.AssessmentItemsResponse;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${teachmate.api.prefix}/assessments/{assessmentId}/items")
@RequiredArgsConstructor
public class AssessmentItemsController {
  private final ComposeAssessment composition;

  @GetMapping
  @PreAuthorize(
      "@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE') or @tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_REVIEW')")
  AssessmentItemsResponse get(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID assessmentId) {
    return AssessmentItemsResponses.from(composition.get(tenant, assessmentId));
  }

  @PutMapping
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')")
  AssessmentItemsResponse replace(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @Valid @RequestBody ReplaceItemsRequest request) {
    List<AssessmentItem> items = new ArrayList<>();
    for (int i = 0; i < request.items().size(); i++) {
      ItemRequest item = request.items().get(i);
      try {
        items.add(new AssessmentItem(item.questionId(), item.questionVersion(), item.points()));
      } catch (AssessmentPolicyException exception) {
        throw new AssessmentPolicyException(exception.error(), "items." + i + ".points");
      }
    }
    return AssessmentItemsResponses.from(
        composition.replace(tenant, assessmentId, request.expectedItemsVersion(), items).view());
  }

  record ReplaceItemsRequest(
      @NotNull @Min(0) Integer expectedItemsVersion,
      @NotNull @Size(max = 200) List<@NotNull @Valid ItemRequest> items) {}

  record ItemRequest(
      @NotNull UUID questionId,
      @NotNull @Min(1) Integer questionVersion,
      @NotNull
          @DecimalMin(value = "0", inclusive = false)
          @DecimalMax("100")
          @Digits(integer = 3, fraction = 2)
          BigDecimal points) {}
}
