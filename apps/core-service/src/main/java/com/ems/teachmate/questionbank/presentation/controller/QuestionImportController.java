package com.ems.teachmate.questionbank.presentation.controller;

import com.ems.teachmate.media.application.port.out.ObjectStorage.StoredObject;
import com.ems.teachmate.questionbank.application.port.in.QuestionImportUseCase;
import com.ems.teachmate.questionbank.application.port.in.QuestionImportUseCase.BulkResult;
import com.ems.teachmate.questionbank.application.query.*;
import com.ems.teachmate.questionbank.domain.exception.QuestionImportException;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.ImportStatus;
import com.ems.teachmate.questionbank.presentation.controller.QuestionMetadataController.SaveQuestionRequest;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("${teachmate.api.prefix}/question-imports")
@RequiredArgsConstructor
public class QuestionImportController {
  private final QuestionImportUseCase imports;

  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.ACCEPTED)
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  QuestionImportView extract(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam MultipartFile file,
      @RequestHeader("Idempotency-Key") UUID requestKey) {
    if (file.getSize() > 10 * 1024 * 1024)
      throw new QuestionImportException("Tệp không được vượt quá 10 MB.");
    try {
      return imports.extract(
          tenant, file.getBytes(), file.getOriginalFilename(), file.getContentType(), requestKey);
    } catch (IOException e) {
      throw new QuestionImportException("Không thể đọc tệp tải lên.");
    }
  }

  @GetMapping("/{importId}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  QuestionImportView get(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID importId) {
    return imports.get(tenant, importId);
  }

  @GetMapping("/{importId}/source")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ResponseEntity<InputStreamResource> source(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID importId) {
    StoredObject source = imports.source(tenant, importId);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=source-document")
        .contentType(MediaType.parseMediaType(source.contentType()))
        .body(new InputStreamResource(source.content()));
  }

  @PostMapping("/{importId}/candidates/{candidateIndex}/verification")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  QuestionView verify(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID importId,
      @PathVariable @Min(0) int candidateIndex,
      @RequestHeader("Idempotency-Key") UUID requestKey,
      @Valid @RequestBody VerifyRequest request) {
    return imports.verify(
        importId,
        candidateIndex,
        request.question().command(tenant, null),
        request.verifiedFields(),
        request.allowDuplicate());
  }

  @GetMapping
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  List<QuestionImportView> list(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @RequestParam(required = false) ImportStatus status,
      @RequestParam(defaultValue = "0") @Min(0) int page) {
    return imports.list(tenant, status, page);
  }

  @GetMapping("/{importId}/media/{sha256}")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  ResponseEntity<InputStreamResource> media(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID importId,
      @PathVariable String sha256) {
    StoredObject media = imports.media(tenant, importId, sha256);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.parseMediaType(media.contentType()))
        .body(new InputStreamResource(media.content()));
  }

  @PostMapping("/{importId}/retry")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  QuestionImportView retry(
      @RequestAttribute("tenantContext") TenantContext tenant, @PathVariable UUID importId) {
    return imports.retry(tenant, importId);
  }

  @PostMapping("/{importId}/candidates/{candidateIndex}/discard")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  QuestionImportView discard(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID importId,
      @PathVariable @Min(0) int candidateIndex) {
    return imports.discard(tenant, importId, candidateIndex);
  }

  @PostMapping("/{importId}/taxonomy")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  QuestionImportView taxonomy(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID importId,
      @RequestBody @Valid TaxonomyRequest request) {
    return imports.taxonomy(
        tenant,
        importId,
        request.candidateIndexes(),
        request.subject(),
        request.cognitiveLevel(),
        request.concepts());
  }

  @PostMapping("/{importId}/verifications")
  @PreAuthorize("@tenantAuthorization.hasPermission(authentication, #tenant, 'CONTENT_AUTHOR')")
  List<BulkResult> verifyMany(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @PathVariable UUID importId,
      @RequestBody @Valid IndexesRequest request) {
    return imports.verifyMany(tenant, importId, request.candidateIndexes());
  }

  record IndexesRequest(
      @NotEmpty @Size(max = 100) List<@NotNull @Min(0) Integer> candidateIndexes) {}

  record TaxonomyRequest(
      @NotEmpty @Size(max = 100) List<@NotNull @Min(0) Integer> candidateIndexes,
      @NotBlank @Size(max = 120) String subject,
      @NotNull CognitiveLevel cognitiveLevel,
      @NotEmpty @Size(max = 100) List<@NotBlank @Size(max = 120) String> concepts) {}

  record VerifyRequest(
      @NotNull @Valid SaveQuestionRequest question,
      @NotNull @Size(min = 6, max = 6) List<@NotBlank String> verifiedFields,
      boolean allowDuplicate) {}
}
