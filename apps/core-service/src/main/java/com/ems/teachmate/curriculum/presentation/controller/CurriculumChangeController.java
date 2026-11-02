package com.ems.teachmate.curriculum.presentation.controller;

import com.ems.teachmate.curriculum.application.port.in.CurriculumChangeUseCase;
import com.ems.teachmate.curriculum.application.query.CurriculumChangePageView;
import com.ems.teachmate.curriculum.presentation.mapper.CurriculumChangeViewMapper;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/curriculum")
@RequiredArgsConstructor
public class CurriculumChangeController {
  private final CurriculumChangeUseCase changes;
  private final CurriculumChangeViewMapper mapper;

  @GetMapping("/subjects/{subjectId}/changes")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  CurriculumChangePageView subjectChanges(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID subjectId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return mapper.toView(changes.subjectChanges(tenant, subjectId, page, size));
  }

  @GetMapping("/concepts/{conceptId}/changes")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  CurriculumChangePageView conceptChanges(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID conceptId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return mapper.toView(changes.conceptChanges(tenant, conceptId, page, size));
  }
}
