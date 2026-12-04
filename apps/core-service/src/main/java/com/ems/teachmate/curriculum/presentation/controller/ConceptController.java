package com.ems.teachmate.curriculum.presentation.controller;

import com.ems.teachmate.curriculum.application.command.CreateConceptCommand;
import com.ems.teachmate.curriculum.application.command.ReorderConceptsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateConceptCommand;
import com.ems.teachmate.curriculum.application.port.in.ConceptSearchUseCase;
import com.ems.teachmate.curriculum.application.port.in.ConceptUseCase;
import com.ems.teachmate.curriculum.application.query.ConceptSearchResult;
import com.ems.teachmate.curriculum.application.query.ConceptView;
import com.ems.teachmate.curriculum.presentation.dto.CreateConceptRequest;
import com.ems.teachmate.curriculum.presentation.dto.ReorderConceptsRequest;
import com.ems.teachmate.curriculum.presentation.dto.UpdateConceptRequest;
import com.ems.teachmate.platform.presentation.ApiResponse;
import com.ems.teachmate.platform.presentation.IdempotentCreate;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/curriculum")
@RequiredArgsConstructor
public class ConceptController {
  private final IdempotentCreate idempotency;
  private final ConceptUseCase concepts;
  private final ConceptSearchUseCase searches;

  @GetMapping("/concepts")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_READ')")
  List<ConceptSearchResult> search(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(required = false) UUID subjectId,
      @RequestParam(required = false) String q,
      @RequestParam(required = false) Integer limit) {
    return searches.search(tenant, subjectId, q, limit);
  }

  @PostMapping("/topics/{lessonId}/concepts")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ApiResponse<?> create(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestHeader("Idempotency-Key") String key,
      @PathVariable UUID lessonId,
      @RequestBody CreateConceptRequest request) {
    return idempotency.execute(
        tenant,
        "curriculum.concept.create" + ":" + lessonId,
        key,
        request,
        "CONTENT_AUTHOR",
        () ->
            concepts.create(
                new CreateConceptCommand(tenant, lessonId, request.name(), request.description())));
  }

  @PutMapping("/topics/{lessonId}/concepts/order")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  List<ConceptView> reorder(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID lessonId,
      @RequestBody ReorderConceptsRequest request) {
    return concepts.reorder(new ReorderConceptsCommand(tenant, lessonId, request.conceptIds()));
  }

  @PatchMapping("/concepts/{conceptId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ConceptView update(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID conceptId,
      @RequestBody UpdateConceptRequest request) {
    return concepts.update(
        new UpdateConceptCommand(
            tenant, conceptId, request.name(), request.description(), request.lessonId()));
  }

  @PostMapping("/concepts/{conceptId}/archive")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ConceptView archive(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID conceptId) {
    return concepts.archive(tenant, conceptId);
  }

  @PostMapping("/concepts/{conceptId}/restore")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ConceptView restore(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID conceptId) {
    return concepts.restore(tenant, conceptId);
  }

  @DeleteMapping("/concepts/{conceptId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ResponseEntity<Void> delete(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID conceptId) {
    concepts.delete(tenant, conceptId);
    return ResponseEntity.noContent().build();
  }
}
