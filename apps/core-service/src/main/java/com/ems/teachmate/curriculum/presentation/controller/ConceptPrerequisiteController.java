package com.ems.teachmate.curriculum.presentation.controller;

import com.ems.teachmate.curriculum.application.port.in.ConceptPrerequisiteUseCase;
import com.ems.teachmate.curriculum.application.query.ConceptPrerequisiteChainView;
import com.ems.teachmate.curriculum.application.query.ConceptPrerequisitesView;
import com.ems.teachmate.curriculum.presentation.dto.AddConceptPrerequisiteRequest;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/curriculum")
@RequiredArgsConstructor
public class ConceptPrerequisiteController {
  private final ConceptPrerequisiteUseCase prerequisites;

  @GetMapping("/concepts/{conceptId}/prerequisites")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  ConceptPrerequisitesView direct(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID conceptId) {
    return prerequisites.direct(tenant, conceptId);
  }

  @GetMapping("/concepts/{conceptId}/prerequisite-chain")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  ConceptPrerequisiteChainView chain(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID conceptId,
      @RequestParam(defaultValue = "UPSTREAM") String direction,
      @RequestParam(required = false) String depth) {
    return prerequisites.chain(tenant, conceptId, direction, depth);
  }

  @PostMapping("/concepts/{conceptId}/prerequisites")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ResponseEntity<Void> add(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID conceptId,
      @RequestBody AddConceptPrerequisiteRequest request) {
    prerequisites.add(tenant, conceptId, request.prerequisiteId(), request.source());
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/concepts/{conceptId}/prerequisites/{prerequisiteId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ResponseEntity<Void> remove(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID conceptId,
      @PathVariable UUID prerequisiteId) {
    prerequisites.remove(tenant, conceptId, prerequisiteId);
    return ResponseEntity.noContent().build();
  }
}
