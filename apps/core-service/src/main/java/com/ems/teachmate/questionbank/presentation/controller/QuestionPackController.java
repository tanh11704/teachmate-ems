package com.ems.teachmate.questionbank.presentation.controller;

import com.ems.teachmate.media.application.port.in.ProfileMediaUseCase;
import com.ems.teachmate.media.application.port.out.ObjectStorage.StoredObject;
import com.ems.teachmate.media.domain.model.MediaPurpose;
import com.ems.teachmate.platform.application.service.RequestHash;
import com.ems.teachmate.platform.presentation.ApiResponse;
import com.ems.teachmate.platform.presentation.IdempotentCreate;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Candidate;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.DraftInput;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.DraftSummary;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.ItemInput;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Page;
import com.ems.teachmate.questionbank.domain.model.QuestionPack;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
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
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("${teachmate.api.prefix}/marketplace/question-packs")
@PreAuthorize("hasAuthority('PERMISSION_QUESTION_PACK_AUTHOR')")
@RequiredArgsConstructor
public class QuestionPackController {
  private final QuestionPackAuthoring packs;
  private final ProfileMediaUseCase media;
  private final IdempotentCreate idempotency;

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  ApiResponse<?> create(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody SaveDraftRequest body) {
    requireScopedClaim(jwt, tenant);
    packs.requireAccess(tenant);
    return idempotency.execute(
        tenant,
        "questionpack.create",
        key,
        body,
        QuestionPackAuthoring.PERMISSION,
        () -> packs.create(tenant, body.input()));
  }

  @GetMapping("/authoring/drafts")
  Page<DraftSummary> drafts(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    requireScopedClaim(jwt, tenant);
    return packs.list(tenant, page, size);
  }

  @GetMapping("/candidates")
  Page<Candidate> candidates(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "") @Size(max = 200) String q,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    requireScopedClaim(jwt, tenant);
    return packs.candidates(tenant, q, page, size);
  }

  @GetMapping("/authoring/drafts/{packId}")
  QuestionPack get(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID packId) {
    requireScopedClaim(jwt, tenant);
    return packs.get(tenant, packId);
  }

  @PutMapping("/authoring/drafts/{packId}")
  QuestionPack update(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID packId,
      @RequestParam @Min(1) int expectedDraftRevision,
      @Valid @RequestBody SaveDraftRequest body) {
    requireScopedClaim(jwt, tenant);
    return packs.update(tenant, packId, expectedDraftRevision, body.input());
  }

  @PostMapping("/authoring/drafts/{packId}/review-submissions")
  QuestionPack submit(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID packId,
      @RequestParam @Min(1) int expectedDraftRevision) {
    requireScopedClaim(jwt, tenant);
    return packs.submitForReview(tenant, packId, expectedDraftRevision);
  }

  @PostMapping(value = "/cover-images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  ApiResponse<?> uploadCover(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @RequestHeader("Idempotency-Key") String key,
      @RequestParam MultipartFile file)
      throws IOException {
    requireScopedClaim(jwt, tenant);
    packs.requireAccess(tenant);
    CoverUploadHash hash =
        new CoverUploadHash(
            file.getOriginalFilename(), file.getContentType(), RequestHash.sha256(file.getBytes()));
    return idempotency.execute(
        tenant,
        "questionpack.upload-cover",
        key,
        hash,
        QuestionPackAuthoring.PERMISSION,
        () ->
            media.upload(
                tenant.accountId(), tenant.tenantId(), MediaPurpose.QUESTION_PACK_COVER, file));
  }

  @GetMapping("/cover-images/{mediaId}/content")
  ResponseEntity<InputStreamResource> cover(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID mediaId) {
    requireScopedClaim(jwt, tenant);
    packs.requireAccess(tenant);
    StoredObject object = media.questionPackCover(tenant.accountId(), tenant.tenantId(), mediaId);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.parseMediaType(object.contentType()))
        .body(new InputStreamResource(object.content()));
  }

  private static void requireScopedClaim(Jwt jwt, TenantContext tenant) {
    Map<String, Object> permissions = jwt.getClaimAsMap("permissionsByWorkspace");
    if (permissions == null
        || !(permissions.get(tenant.tenantId().toString()) instanceof List<?> scoped)
        || !scoped.contains(QuestionPackAuthoring.PERMISSION))
      throw new AccessDeniedException(
          "Bạn không có quyền biên soạn gói câu hỏi trong workspace này.");
  }

  record SaveDraftRequest(
      @NotBlank @Size(max = 200) String title,
      @NotBlank @Size(max = 120) String subject,
      @NotBlank @Size(max = 2000) String coverage,
      @NotNull UUID coverMediaId,
      @NotBlank @Size(max = 10000) String terms,
      @NotNull List<@NotNull @Valid ItemRequest> items) {
    DraftInput input() {
      return new DraftInput(
          title,
          subject,
          coverage,
          coverMediaId,
          terms,
          items.stream().map(ItemRequest::input).toList());
    }
  }

  record ItemRequest(
      @NotNull UUID questionId,
      @NotNull @Min(1) Integer version,
      JsonNode rightsBasis,
      JsonNode evidenceReference) {
    ItemInput input() {
      return new ItemInput(questionId, version, text(rightsBasis), text(evidenceReference));
    }

    private static String text(JsonNode field) {
      return field != null && field.isTextual() ? field.asString() : null;
    }
  }

  private record CoverUploadHash(String fileName, String contentType, String checksum) {}
}
