package com.ems.teachmate.assessment.presentation.controller;

import com.ems.teachmate.assessment.application.port.in.ReadItemAnalysis;
import com.ems.teachmate.assessment.application.query.ItemAnalysisReport;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("${teachmate.api.prefix}/assessments/{assessmentId}")
public class ItemAnalysisController {
  private final ReadItemAnalysis reports;

  @GetMapping("/publications/{publicationId}/item-analysis")
  @PreAuthorize(
      """
      (@tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_MANAGE')
       or @tenantAuthorization.hasPermission(authentication, #tenant, 'ASSESSMENT_REVIEW'))
      and @tenantAuthorization.hasPermission(authentication, #tenant, 'LEARNER_ANALYTICS_READ')
      """)
  public ItemAnalysisReport get(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID assessmentId,
      @PathVariable UUID publicationId) {
    return reports.get(tenant, assessmentId, publicationId);
  }
}
