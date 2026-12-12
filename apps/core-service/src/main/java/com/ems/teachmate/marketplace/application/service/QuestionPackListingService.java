package com.ems.teachmate.marketplace.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import com.ems.teachmate.marketplace.application.port.in.QuestionPackListingUseCase;
import com.ems.teachmate.marketplace.application.port.out.QuestionPackListingStore;
import com.ems.teachmate.marketplace.application.port.out.QuestionPackListingStore.Action;
import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException;
import com.ems.teachmate.marketplace.domain.exception.QuestionPackListingException.Kind;
import com.ems.teachmate.marketplace.domain.model.ListingStatus;
import com.ems.teachmate.marketplace.domain.model.PriceVersion;
import com.ems.teachmate.marketplace.domain.model.PriceVersion.Currency;
import com.ems.teachmate.marketplace.domain.model.PriceVersion.LicenseType;
import com.ems.teachmate.marketplace.domain.model.QuestionPackListing;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.Page;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackPublication;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackReview;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackReview.ReviewSummary;
import com.ems.teachmate.questionbank.domain.model.QuestionPack;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Publication;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QuestionPackListingService implements QuestionPackListingUseCase {
  private final QuestionPackListingStore store;
  private final QuestionPackReview review;
  private final QuestionPackPublication publications;
  private final QuestionPackPublishedEvents events;
  private final AccountLookupUseCase accounts;
  private final Clock clock;

  @Override
  public void requireAccess(TenantContext tenant) {
    UUID actor = tenant.accountId();
    UUID workspace = tenant.tenantId();
    if (accounts.workspaceType(workspace).orElse(null) != WorkspaceType.PLATFORM
        || accounts.activeAccount(actor).isEmpty()
        || !accounts.hasEffectivePermission(actor, workspace, PERMISSION))
      throw new AccessDeniedException("Bạn không có quyền duyệt gói câu hỏi.");
  }

  @Override
  public ReviewQueue reviewQueue(TenantContext tenant, int page, int size) {
    requireAccess(tenant);
    Page<ReviewSummary> queue = review.reviewQueue(tenant.tenantId(), page, size);
    return new ReviewQueue(
        queue,
        accounts.accountDisplayNames(
            queue.items().stream().map(ReviewSummary::submittedBy).distinct().toList()));
  }

  @Override
  public ReviewDetail reviewDraft(TenantContext tenant, UUID packId) {
    requireAccess(tenant);
    return reviewDetail(review.reviewDraft(tenant.tenantId(), packId));
  }

  @Override
  @Transactional
  public ReviewDetail returnToDraft(
      TenantContext tenant, UUID packId, int expectedDraftRevision, String note) {
    requireAccess(tenant);
    return reviewDetail(
        review.returnToDraft(
            tenant.tenantId(),
            packId,
            expectedDraftRevision,
            tenant.accountId(),
            requiredNote(note, "/note", "PACK_RETURN_NOTE_INVALID")));
  }

  @Override
  @Transactional
  public PublishResult publish(TenantContext tenant, PublishInput input) {
    requireAccess(tenant);
    QuestionPackListing.validateGrade(input.gradeLevel());
    UUID workspace = tenant.tenantId();
    UUID packId = input.packId();
    UUID reviewer = tenant.accountId();
    // The draft row exists before the listing and serializes first publication across all keys.
    QuestionPack draft = review.lockPack(workspace, packId);
    Optional<QuestionPackListing> previous = store.find(workspace, packId, true);
    if (previous.isPresent()) {
      QuestionPackListing listing = previous.get();
      listing.requirePublished();
      return new PublishResult(detail(listing), false);
    }
    if (draft.status() != QuestionPack.Status.REVIEW)
      throw conflict("PACK_NOT_IN_REVIEW", "Gói chưa được gửi duyệt.");
    if (draft.draftRevision() != input.reviewedDraftRevision())
      throw conflict(
          "PACK_DRAFT_REVISION_CONFLICT", "Bản nháp đã thay đổi. Hãy tải lại gói và thử lại.");
    if (reviewer.equals(draft.submittedBy()) || reviewer.equals(draft.updatedBy()))
      throw new QuestionPackListingException(
          Kind.FORBIDDEN,
          "PACK_SELF_REVIEW_FORBIDDEN",
          "Người phát hành phải khác người gửi duyệt và người chỉnh sửa gần nhất.");
    requireVerified(draft, input.verifiedItems());

    Publication publication =
        publications.freezeReviewedDraft(
            workspace, packId, input.reviewedDraftRevision(), reviewer);
    QuestionPack snapshot = publication.snapshot();
    Instant publishedAt = publication.publishedAt();
    PriceVersion price = newPrice(1, input.price(), reviewer, publishedAt);
    QuestionPackListing listing =
        new QuestionPackListing(
            workspace,
            packId,
            publication.packVersion(),
            snapshot.title(),
            snapshot.subject(),
            snapshot.items().size(),
            snapshot.coverMediaId(),
            ListingStatus.PUBLISHED,
            price.version(),
            reviewer,
            publishedAt,
            null,
            null,
            null,
            publishedAt,
            snapshot.coverage(),
            input.gradeLevel());
    store.insert(listing);
    store.appendPriceVersion(workspace, packId, price);
    store.audit(listing, reviewer, publishedAt, Action.PUBLISHED, price.changeNote());
    if (listing.gradeLevel() != null) store.auditGrade(listing, reviewer, publishedAt, null);
    events.publish(tenant, listing, price);
    return new PublishResult(detail(listing), true);
  }

  @Override
  public ListingPage listings(TenantContext tenant, ListingStatus status, int page, int size) {
    requireAccess(tenant);
    Page<QuestionPackListing> listings = store.list(tenant.tenantId(), status, page, size);
    Set<UUID> actors = new HashSet<>();
    listings.items().forEach(listing -> addListingActors(listing, actors));
    return new ListingPage(listings, accounts.accountDisplayNames(actors));
  }

  @Override
  public ListingDetail listing(TenantContext tenant, UUID packId) {
    requireAccess(tenant);
    return detail(find(tenant.tenantId(), packId, false));
  }

  @Override
  @Transactional
  public ListingDetail createPriceVersion(
      TenantContext tenant, UUID packId, int expectedPriceVersion, PriceInput input) {
    requireAccess(tenant);
    UUID workspace = tenant.tenantId();
    QuestionPackListing listing = find(workspace, packId, true);
    listing.requirePublished();
    if (expectedPriceVersion != listing.currentPriceVersion())
      throw conflict("PACK_PRICE_VERSION_CONFLICT", "Giá đã thay đổi. Hãy tải lại gói và thử lại.");
    Instant at = now();
    PriceVersion price = newPrice(expectedPriceVersion + 1, input, tenant.accountId(), at);
    QuestionPackListing updated = listing.withPriceVersion(price.version(), at);
    store.appendPriceVersion(workspace, packId, price);
    store.update(updated);
    store.audit(updated, tenant.accountId(), at, Action.PRICE_VERSION_CREATED, price.changeNote());
    return detail(updated);
  }

  @Override
  @Transactional
  public ListingDetail unlist(TenantContext tenant, UUID packId, String reason) {
    requireAccess(tenant);
    QuestionPackListing listing = find(tenant.tenantId(), packId, true);
    listing.requirePublished();
    Instant at = now();
    String note = requiredNote(reason, "/reason", "PACK_UNLIST_REASON_INVALID");
    QuestionPackListing updated = listing.unlist(tenant.accountId(), at, note);
    store.update(updated);
    store.audit(updated, tenant.accountId(), at, Action.UNLISTED, note);
    return detail(updated);
  }

  @Override
  @Transactional
  public ListingDetail setGrade(TenantContext tenant, UUID packId, Integer gradeLevel) {
    requireAccess(tenant);
    QuestionPackListing.validateGrade(gradeLevel);
    QuestionPackListing listing = find(tenant.tenantId(), packId, true);
    listing.requirePublished();
    if (Objects.equals(listing.gradeLevel(), gradeLevel)) return detail(listing);
    Instant at = now();
    QuestionPackListing updated = listing.withGrade(gradeLevel, at);
    store.update(updated);
    store.auditGrade(updated, tenant.accountId(), at, listing.gradeLevel());
    return detail(updated);
  }

  private QuestionPackListing find(UUID workspace, UUID packId, boolean lock) {
    return store
        .find(workspace, packId, lock)
        .orElseThrow(
            () ->
                new QuestionPackListingException(
                    Kind.NOT_FOUND, "PACK_NOT_FOUND", "Không tìm thấy gói câu hỏi đã phát hành."));
  }

  private ListingDetail detail(QuestionPackListing listing) {
    List<PriceVersion> history =
        store.priceVersions(listing.workspaceId(), listing.packId(), listing.currentPriceVersion());
    Set<UUID> actors = new HashSet<>();
    addListingActors(listing, actors);
    history.forEach(price -> actors.add(price.createdBy()));
    return new ListingDetail(
        listing, history.getFirst(), history, accounts.accountDisplayNames(actors));
  }

  private static void addListingActors(QuestionPackListing listing, Set<UUID> actors) {
    actors.add(listing.publishedBy());
    if (listing.unlistedBy() != null) actors.add(listing.unlistedBy());
  }

  private ReviewDetail reviewDetail(QuestionPack draft) {
    Set<UUID> actors = new HashSet<>();
    actors.add(draft.createdBy());
    actors.add(draft.updatedBy());
    if (draft.submittedBy() != null) actors.add(draft.submittedBy());
    draft.items().forEach(item -> actors.add(item.declaration().declaredBy()));
    return new ReviewDetail(draft, accounts.accountDisplayNames(actors));
  }

  private static void requireVerified(QuestionPack draft, List<ItemRef> verified) {
    Set<ItemRef> expected =
        draft.items().stream()
            .map(item -> new ItemRef(item.questionId(), item.version()))
            .collect(Collectors.toSet());
    if (expected.isEmpty()
        || verified == null
        || verified.size() != expected.size()
        || !expected.equals(new HashSet<>(verified)))
      throw new QuestionPackListingException(
          "/verifiedItems",
          "PACK_RIGHTS_UNVERIFIED",
          "Cần xác minh quyền phân phối của tất cả câu hỏi.");
  }

  private static PriceVersion newPrice(int version, PriceInput input, UUID actor, Instant at) {
    Currency currency = Currency.VND.name().equals(input.currency()) ? Currency.VND : null;
    return new PriceVersion(
        UUID.randomUUID(),
        version,
        input.amount(),
        currency,
        LicenseType.STANDARD,
        input.licenseTerms(),
        input.changeNote(),
        actor,
        at);
  }

  private static String requiredNote(String input, String field, String code) {
    if (input == null || input.isBlank() || input.codePointCount(0, input.length()) > 500)
      throw new QuestionPackListingException(field, code, "Nhập lý do dài tối đa 500 ký tự.");
    return input.strip();
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }

  private static QuestionPackListingException conflict(String code, String message) {
    return new QuestionPackListingException(Kind.CONFLICT, code, message);
  }
}
