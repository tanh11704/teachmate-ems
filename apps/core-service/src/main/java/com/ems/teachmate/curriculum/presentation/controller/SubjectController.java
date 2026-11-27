package com.ems.teachmate.curriculum.presentation.controller;

import com.ems.teachmate.curriculum.application.command.SaveSubjectCommand;
import com.ems.teachmate.curriculum.application.port.in.SubjectTreeUseCase;
import com.ems.teachmate.curriculum.application.port.in.SubjectUseCase;
import com.ems.teachmate.curriculum.application.query.SubjectTreeView;
import com.ems.teachmate.curriculum.application.query.SubjectView;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.curriculum.presentation.dto.SaveSubjectRequest;
import com.ems.teachmate.platform.presentation.ApiResponse;
import com.ems.teachmate.platform.presentation.IdempotentCreate;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/curriculum/subjects")
@RequiredArgsConstructor
public class SubjectController {
  private final IdempotentCreate idempotency;
  private final SubjectUseCase subjects;
  private final SubjectTreeUseCase trees;

  @GetMapping
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  List<SubjectView> list(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(required = false) String q,
      @RequestParam(required = false) String gradeLevel,
      @RequestParam(required = false) SubjectStatus status) {
    return subjects.list(tenant, q, gradeLevel, status);
  }

  @GetMapping("/{subjectId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  SubjectView get(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID subjectId) {
    return subjects.get(tenant, subjectId);
  }

  @GetMapping("/{subjectId}/tree")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  SubjectTreeView tree(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID subjectId) {
    return trees.tree(tenant, subjectId);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ApiResponse<?> create(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestHeader("Idempotency-Key") String key,
      @RequestBody SaveSubjectRequest request) {
    return idempotency.execute(
        tenant,
        "curriculum.subject.create",
        key,
        request,
        "CONTENT_AUTHOR",
        () ->
            subjects.create(
                new SaveSubjectCommand(
                    tenant, null, request.name(), request.gradeLevel(), request.framework())));
  }

  @PatchMapping("/{subjectId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  SubjectView update(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID subjectId,
      @RequestBody SaveSubjectRequest request) {
    return subjects.update(
        new SaveSubjectCommand(
            tenant, subjectId, request.name(), request.gradeLevel(), request.framework()));
  }

  @PostMapping("/{subjectId}/archive")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  SubjectView archive(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID subjectId) {
    return subjects.archive(tenant, subjectId);
  }

  @PostMapping("/{subjectId}/restore")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  SubjectView restore(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID subjectId) {
    return subjects.restore(tenant, subjectId);
  }
}
