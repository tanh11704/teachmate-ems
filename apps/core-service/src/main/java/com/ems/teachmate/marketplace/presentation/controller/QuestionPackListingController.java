package com.ems.teachmate.marketplace.presentation.controller;

import static com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase.PERMISSION;

import com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase.ItemRef;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase.ListingPage;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase.PriceInput;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase.PublishInput;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase.PublishResult;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase.ReviewQueue;
import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException;
import com.ems.teachmate.marketplace.domain.model.ListingStatus;
import com.ems.teachmate.marketplace.presentation.controller.QuestionPackListingViews.ListingDetailView;
import com.ems.teachmate.marketplace.presentation.controller.QuestionPackListingViews.ListingView;
import com.ems.teachmate.marketplace.presentation.controller.QuestionPackListingViews.ReviewSummaryView;
import com.ems.teachmate.marketplace.presentation.controller.QuestionPackListingViews.ReviewView;
import com.ems.teachmate.media.application.port.in.ProfileMediaUseCase;
import com.ems.teachmate.media.application.port.out.ObjectStorage.StoredObject;
import com.ems.teachmate.platform.presentation.ApiResponse;
import com.ems.teachmate.platform.presentation.IdempotentCreate;
import com.ems.teachmate.platform.presentation.IdempotentCreate.CreateResult;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Page;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraints.CodePointLength;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("${teachmate.api.prefix}/marketplace/question-packs")
@PreAuthorize("hasAuthority('PERMISSION_QUESTION_PACK_REVIEW')")
@RequiredArgsConstructor
public class QuestionPackListingController {
  private final QuestionPackListingUseCase packs;
  private final IdempotentCreate idempotency;
  private final ProfileMediaUseCase media;

  @GetMapping("/reviews")
  Page<ReviewSummaryView> reviews(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    requireScopedClaim(jwt, tenant);
    ReviewQueue result = packs.reviewQueue(tenant, page, size);
    return new Page<>(
        result.page().items().stream()
            .map(item -> ReviewSummaryView.from(item, result.displayNames()))
            .toList(),
        result.page().hasNext());
  }

  @GetMapping("/reviews/{packId}")
  ReviewView review(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID packId) {
    requireScopedClaim(jwt, tenant);
    return ReviewView.from(packs.reviewDraft(tenant, packId));
  }

  @PostMapping("/reviews/{packId}/returns")
  ReviewView returnToDraft(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID packId,
      @RequestParam @Min(1) int expectedDraftRevision,
      @Valid @RequestBody ReturnRequest body) {
    requireScopedClaim(jwt, tenant);
    return ReviewView.from(packs.returnToDraft(tenant, packId, expectedDraftRevision, body.note()));
  }

  @PostMapping("/{packId}/publish")
  ApiResponse<?> publish(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID packId,
      @RequestHeader("Idempotency-Key") String key,
      @Valid @RequestBody PublishRequest body,
      HttpServletResponse response) {
    requireScopedClaim(jwt, tenant);
    packs.requireAccess(tenant);
    ApiResponse<?> receipt =
        idempotency.executeForResource(
            tenant,
            "questionpack.publish",
            key,
            packId.toString(),
            body,
            PERMISSION,
            () -> {
              PublishResult result = packs.publish(tenant, body.input(packId));
              return new CreateResult(ListingDetailView.from(result.detail()), result.created());
            });
    response.setStatus("RESOURCE_CREATED".equals(receipt.code()) ? 201 : 200);
    return receipt;
  }

  @GetMapping("/listings")
  Page<ListingView> listings(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(required = false) ListingStatus status,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    requireScopedClaim(jwt, tenant);
    ListingPage result = packs.listings(tenant, status, page, size);
    return new Page<>(
        result.page().items().stream()
            .map(item -> ListingView.from(item, result.displayNames()))
            .toList(),
        result.page().hasNext());
  }

  @GetMapping("/listings/{packId}")
  ListingDetailView listing(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID packId) {
    requireScopedClaim(jwt, tenant);
    return ListingDetailView.from(packs.listing(tenant, packId));
  }

  @PutMapping("/listings/{packId}/grade")
  ListingDetailView setGrade(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID packId,
      @RequestBody GradeRequest body) {
    requireScopedClaim(jwt, tenant);
    return ListingDetailView.from(packs.setGrade(tenant, packId, grade(body.gradeLevel())));
  }

  @PostMapping("/listings/{packId}/price-versions")
  @ResponseStatus(HttpStatus.CREATED)
  ListingDetailView createPriceVersion(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID packId,
      @RequestParam @Min(1) int expectedPriceVersion,
      @Valid @RequestBody PriceRequest body) {
    requireScopedClaim(jwt, tenant);
    return ListingDetailView.from(
        packs.createPriceVersion(tenant, packId, expectedPriceVersion, body.input()));
  }

  @PostMapping("/listings/{packId}/unlisting")
  ListingDetailView unlist(
      @RequestAttribute("tenantContext") TenantContext tenant,
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID packId,
      @Valid @RequestBody UnlistRequest body) {
    requireScopedClaim(jwt, tenant);
    return ListingDetailView.from(packs.unlist(tenant, packId, body.reason()));
  }

  @GetMapping("/reviews/cover-images/{mediaId}/content")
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
        || !scoped.contains(PERMISSION))
      throw new AccessDeniedException("Bạn không có quyền duyệt gói câu hỏi trong workspace này.");
  }

  record PublishRequest(
      @NotNull @Min(1) Integer reviewedDraftRevision,
      @NotNull List<@NotNull @Valid ItemRequest> verifiedItems,
      @NotNull @Positive @Digits(integer = 19, fraction = 0) @DecimalMax("9223372036854775807")
          BigDecimal amount,
      @NotBlank String currency,
      @NotBlank @CodePointLength(max = 10000) String licenseTerms,
      @CodePointLength(max = 500) String changeNote,
      JsonNode gradeLevel) {
    PublishInput input(UUID packId) {
      return new PublishInput(
          packId,
          reviewedDraftRevision,
          verifiedItems.stream()
              .map(item -> new ItemRef(item.questionId(), item.version()))
              .toList(),
          new PriceInput(amount.longValueExact(), currency, licenseTerms, changeNote),
          grade(gradeLevel));
    }
  }

  record ItemRequest(@NotNull UUID questionId, @NotNull @Min(1) Integer version) {}

  record PriceRequest(
      @NotNull @Positive @Digits(integer = 19, fraction = 0) @DecimalMax("9223372036854775807")
          BigDecimal amount,
      @NotBlank String currency,
      @NotBlank @CodePointLength(max = 10000) String licenseTerms,
      @CodePointLength(max = 500) String changeNote) {
    PriceInput input() {
      return new PriceInput(amount.longValueExact(), currency, licenseTerms, changeNote);
    }
  }

  record ReturnRequest(@NotBlank @CodePointLength(max = 500) String note) {}

  record UnlistRequest(@NotBlank @CodePointLength(max = 500) String reason) {}

  record GradeRequest(
      @com.fasterxml.jackson.annotation.JsonProperty(required = true) JsonNode gradeLevel) {}

  private static Integer grade(JsonNode value) {
    if (value == null || value.isNull()) return null;
    if (!value.isIntegralNumber() || !value.canConvertToInt())
      throw new QuestionPackListingException(
          QuestionPackListingException.Kind.BAD_REQUEST,
          "PACK_GRADE_INVALID",
          "Khối lớp phải là số nguyên từ 1 đến 12.");
    return value.intValue();
  }
}
