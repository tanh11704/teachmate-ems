package com.ems.teachmate.curriculum.presentation.controller;

import com.ems.teachmate.curriculum.application.port.in.PlatformTaxonomyUseCase;
import com.ems.teachmate.curriculum.application.port.in.TaxonomyPublishingUseCase;
import com.ems.teachmate.curriculum.application.port.in.TaxonomyPublishingUseCase.DraftChanges;
import com.ems.teachmate.curriculum.application.query.PlatformTaxonomyTreeView;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
@RequestMapping("${teachmate.api.prefix}/curriculum/platform")
@RequiredArgsConstructor
public class PlatformTaxonomyController {
  private final PlatformTaxonomyUseCase taxonomy;
  private final TaxonomyPublishingUseCase publishing;

  @GetMapping("/draft/changes")
  @PreAuthorize("@taxonomyPublishingService.isPublisher(#tenant)")
  DraftChanges changes(@RequestAttribute("tenantContext") TenantContext tenant) {
    return publishing.changes(tenant);
  }

  @GetMapping("/subjects")
  List<PlatformTaxonomyTreeView.Summary> subjects(
      @RequestAttribute("tenantContext") TenantContext tenant) {
    return taxonomy.subjects(tenant);
  }

  @GetMapping("/subjects/{subjectId}/tree")
  PlatformTaxonomyTreeView tree(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID subjectId) {
    return taxonomy.tree(tenant, subjectId);
  }
}
