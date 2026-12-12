package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import com.ems.teachmate.media.application.port.in.ProfileMediaUseCase;
import com.ems.teachmate.media.domain.exception.MediaAccessDeniedException;
import com.ems.teachmate.media.domain.exception.MediaNotFoundException;
import com.ems.teachmate.media.domain.model.MediaPurpose;
import com.ems.teachmate.questionbank.application.port.in.PublishedQuestionPackContent;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackPublication;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackReview;
import com.ems.teachmate.questionbank.application.port.out.QuestionPackStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionPackStore.Action;
import com.ems.teachmate.questionbank.application.port.out.QuestionPackStore.ReviewAction;
import com.ems.teachmate.questionbank.application.port.out.QuestionRevisionStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionStore;
import com.ems.teachmate.questionbank.domain.exception.QuestionPackException;
import com.ems.teachmate.questionbank.domain.exception.QuestionPackException.Kind;
import com.ems.teachmate.questionbank.domain.exception.QuestionPackException.Violation;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionPack;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Declaration;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.DeclarationStatus;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Item;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Provenance;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Publication;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.RightsBasis;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QuestionPackService
    implements QuestionPackAuthoring,
        QuestionPackPublication,
        QuestionPackReview,
        PublishedQuestionPackContent {
  private final QuestionPackStore packs;
  private final QuestionStore questions;
  private final QuestionRevisionStore revisions;
  private final AccountLookupUseCase accounts;
  private final ProfileMediaUseCase media;
  private final Clock clock;

  @Override
  public void requireAccess(TenantContext tenant) {
    requirePlatform(tenant.tenantId());
    if (accounts.activeAccount(tenant.accountId()).isEmpty()
        || !accounts.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), PERMISSION))
      throw new AccessDeniedException("Bạn không có quyền biên soạn gói câu hỏi.");
  }

  private void requirePlatform(UUID workspaceId) {
    if (accounts.workspaceType(workspaceId).orElse(null) != WorkspaceType.PLATFORM)
      throw new AccessDeniedException("Gói câu hỏi phải thuộc workspace nền tảng.");
  }

  @Override
  public List<Question> firstQuestions(UUID workspaceId, UUID packId, int packVersion, int limit) {
    requirePlatform(workspaceId);
    QuestionPack snapshot =
        packs
            .publishedSnapshot(workspaceId, packId, packVersion)
            .orElseThrow(QuestionPackService::notFound);
    return snapshot.items().stream()
        .limit(limit)
        .map(
            item ->
                revisions
                    .find(workspaceId, item.questionId(), item.version())
                    .orElseThrow(QuestionPackService::questionNotFound))
        .toList();
  }

  @Override
  public Page<DraftSummary> list(TenantContext tenant, int page, int size) {
    requireAccess(tenant);
    return packs.list(tenant.tenantId(), page, size);
  }

  @Override
  public Page<Candidate> candidates(TenantContext tenant, String query, int page, int size) {
    requireAccess(tenant);
    return packs.candidates(tenant.tenantId(), query == null ? "" : query.strip(), page, size);
  }

  @Override
  public QuestionPack get(TenantContext tenant, UUID packId) {
    requireAccess(tenant);
    return draft(tenant.tenantId(), packId, false);
  }

  @Override
  @Transactional
  public QuestionPack create(TenantContext tenant, DraftInput input) {
    requireAccess(tenant);
    requireItems(input.items());
    return save(tenant, UUID.randomUUID(), null, input);
  }

  @Override
  @Transactional
  public QuestionPack update(
      TenantContext tenant, UUID packId, int expectedRevision, DraftInput input) {
    requireAccess(tenant);
    QuestionPack existing = draft(tenant.tenantId(), packId, true);
    if (existing.status() == QuestionPack.Status.REVIEW)
      throw conflict("PACK_IN_REVIEW", "Gói đang chờ duyệt nên không thể sửa.");
    requireRevision(existing, expectedRevision);
    return save(tenant, packId, existing, input);
  }

  @Override
  @Transactional
  public QuestionPack submitForReview(TenantContext tenant, UUID packId, int expectedRevision) {
    requireAccess(tenant);
    UUID workspaceId = tenant.tenantId();
    QuestionPack draft = draft(workspaceId, packId, true);
    requireRevision(draft, expectedRevision);
    if (draft.status() == QuestionPack.Status.REVIEW) return draft;
    Instant now = clock.instant();
    revalidate(workspaceId, draft, now);
    QuestionPack submitted = draft.submit(tenant.accountId(), now);
    packs.saveReviewState(workspaceId, submitted);
    packs.auditReview(
        workspaceId,
        packId,
        tenant.accountId(),
        now,
        ReviewAction.REVIEW_SUBMITTED,
        expectedRevision,
        null);
    return submitted;
  }

  @Override
  public Page<ReviewSummary> reviewQueue(UUID workspaceId, int page, int size) {
    requirePlatform(workspaceId);
    return packs.reviewQueue(workspaceId, page, size);
  }

  @Override
  public QuestionPack reviewDraft(UUID workspaceId, UUID packId) {
    requirePlatform(workspaceId);
    QuestionPack draft = draft(workspaceId, packId, false);
    if (draft.status() != QuestionPack.Status.REVIEW) throw notFound();
    return draft;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public QuestionPack lockPack(UUID workspaceId, UUID packId) {
    requirePlatform(workspaceId);
    return packs.find(workspaceId, packId, true).orElseThrow(QuestionPackService::notFound);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public QuestionPack returnToDraft(
      UUID workspaceId, UUID packId, int expectedRevision, UUID reviewer, String note) {
    requirePlatform(workspaceId);
    QuestionPack draft = draft(workspaceId, packId, true);
    requireReview(draft);
    requireRevision(draft, expectedRevision);
    Instant now = clock.instant();
    QuestionPack returned = draft.returnToDraft(now);
    packs.saveReviewState(workspaceId, returned);
    packs.auditReview(
        workspaceId, packId, reviewer, now, ReviewAction.REVIEW_RETURNED, expectedRevision, note);
    return returned;
  }

  private QuestionPack draft(UUID workspaceId, UUID packId, boolean lock) {
    QuestionPack draft =
        packs.find(workspaceId, packId, lock).orElseThrow(QuestionPackService::notFound);
    if (packs.publication(workspaceId, packId).isPresent()) {
      if (!lock) throw notFound();
      throw conflict("PACK_ALREADY_PUBLISHED", "Phiên bản đã phát hành không thể sửa.");
    }
    return draft;
  }

  private QuestionPack save(
      TenantContext tenant, UUID id, QuestionPack previous, DraftInput input) {
    UUID workspaceId = tenant.tenantId();
    UUID actor = tenant.accountId();
    Instant now = clock.instant();
    Map<UUID, Item> previousItems = byQuestion(previous == null ? List.of() : previous.items());
    List<Item> items = validateItems(workspaceId, actor, input.items(), previousItems, now);
    if (previous == null || !previous.coverMediaId().equals(input.coverMediaId())) {
      try {
        media.requireAssignable(
            actor, workspaceId, input.coverMediaId(), MediaPurpose.QUESTION_PACK_COVER);
      } catch (MediaAccessDeniedException | MediaNotFoundException exception) {
        throw new QuestionPackException(
            List.of(
                new Violation(
                    "/coverMediaId",
                    "PACK_COVER_INVALID",
                    "Ảnh bìa không khả dụng trong workspace nền tảng.")));
      }
    }
    QuestionPack saved =
        new QuestionPack(
            id,
            input.title().strip(),
            input.subject().strip(),
            input.coverage().strip(),
            input.coverMediaId(),
            input.terms().strip(),
            QuestionPack.Status.DRAFT,
            previous == null ? 1 : previous.draftRevision() + 1,
            previous == null ? actor : previous.createdBy(),
            actor,
            previous == null ? now : previous.createdAt(),
            now,
            null,
            null,
            items);
    packs.save(workspaceId, saved);
    packs.auditDraft(workspaceId, saved, previous == null);
    auditChanges(workspaceId, saved, previousItems);
    return saved;
  }

  private List<Item> validateItems(
      UUID workspaceId,
      UUID actor,
      List<ItemInput> inputs,
      Map<UUID, Item> previousItems,
      Instant at) {
    Map<UUID, Question> current = new HashMap<>();
    List<UUID> selectedIds =
        inputs.stream().map(ItemInput::questionId).distinct().sorted().toList();
    for (UUID id : selectedIds) {
      current.put(
          id,
          questions
              .findForUpdate(workspaceId, id)
              .filter(question -> canCheckEligibility(question, actor))
              .orElseThrow(QuestionPackService::questionNotFound));
    }
    List<Violation> errors = new ArrayList<>();
    List<Item> items = new ArrayList<>();
    for (int index = 0; index < inputs.size(); index++) {
      ItemInput input = inputs.get(index);
      Question live = current.get(input.questionId());
      Question pinned =
          revisions
              .find(workspaceId, input.questionId(), input.version())
              .filter(question -> canCheckEligibility(question, actor))
              .orElseThrow(QuestionPackService::questionNotFound);
      String pointer = "/items/" + index;
      int previousErrors = errors.size();
      checkQuestion(live, pinned, pointer, errors);
      RightsBasis basis = parseBasis(input.rightsBasis(), pointer, errors);
      String evidence = input.evidenceReference() == null ? "" : input.evidenceReference().strip();
      if (evidence.isEmpty()
          || input.evidenceReference().codePointCount(0, input.evidenceReference().length()) > 1000)
        errors.add(
            new Violation(
                pointer + "/evidenceReference",
                "PACK_RIGHTS_EVIDENCE_INVALID",
                "Nhập dẫn chứng quyền phân phối dài tối đa 1.000 ký tự."));
      if (errors.size() == previousErrors) {
        Item previous = previousItems.get(input.questionId());
        Declaration declaration =
            previous != null
                    && previous.version() == input.version()
                    && previous.declaration().rightsBasis() == basis
                    && previous.declaration().evidenceReference().equals(evidence)
                ? previous.declaration()
                : new Declaration(
                    basis, evidence, actor, at, DeclarationStatus.DECLARED, null, null);
        items.add(
            new Item(
                pinned.id(),
                pinned.version(),
                excerpt(pinned.content()),
                Provenance.from(pinned),
                declaration));
      }
    }
    if (selectedIds.size() != inputs.size())
      throw conflict("PACK_QUESTION_DUPLICATE", "Một câu hỏi chỉ được thêm một lần vào gói.");
    if (!errors.isEmpty()) throw new QuestionPackException(errors);
    return items;
  }

  // An owner can receive an eligibility error for their own item. Licensed content is
  // never returned by this flow, and another author's inaccessible items stay hidden.
  private static boolean canCheckEligibility(Question question, UUID actor) {
    return question.isReadableBy(actor) || question.authorId().equals(actor);
  }

  private static void checkQuestion(
      Question live, Question pinned, String pointer, List<Violation> errors) {
    QuestionVisibility visibility =
        live.visibility() == QuestionVisibility.PLATFORM ? pinned.visibility() : live.visibility();
    if (visibility != QuestionVisibility.PLATFORM) {
      errors.add(
          new Violation(
              pointer + "/questionId",
              "PACK_QUESTION_" + visibility.name(),
              "Chỉ câu hỏi thuộc sở hữu nền tảng mới được thêm vào gói."));
      return;
    }
    QuestionLifecycle state =
        switch (live.lifecycle()) {
          case ARCHIVED, RETIRED -> live.lifecycle();
          default -> pinned.lifecycle();
        };
    switch (state) {
      case APPROVED, PILOT, CALIBRATED, PRODUCTION -> {}
      default ->
          errors.add(
              new Violation(
                  pointer + "/version",
                  "PACK_QUESTION_" + state.name(),
                  "Phiên bản câu hỏi phải đang ở trạng thái đã được duyệt."));
    }
    if (!Provenance.from(pinned).declared())
      errors.add(
          new Violation(
              pointer + "/questionId",
              "PACK_QUESTION_PROVENANCE_UNDECLARED",
              "Câu hỏi chưa khai báo nguồn gốc."));
  }

  private static RightsBasis parseBasis(String value, String pointer, List<Violation> errors) {
    if (value != null) {
      for (RightsBasis basis : RightsBasis.values()) {
        if (basis.name().equals(value)) return basis;
      }
    }
    errors.add(
        new Violation(
            pointer + "/rightsBasis",
            "PACK_RIGHTS_BASIS_INVALID",
            "Chọn căn cứ quyền phân phối cho câu hỏi."));
    return null;
  }

  private void auditChanges(UUID workspaceId, QuestionPack saved, Map<UUID, Item> previousItems) {
    Map<UUID, Item> remaining = byQuestion(saved.items());
    for (Item old : previousItems.values()) {
      Item current = remaining.get(old.questionId());
      if (current == null || current.version() != old.version())
        audit(workspaceId, saved, Action.ITEM_REMOVED, old);
    }
    for (Item item : saved.items()) {
      Item old = previousItems.get(item.questionId());
      if (old == null || old.version() != item.version()) {
        audit(workspaceId, saved, Action.ITEM_ADDED, item);
      } else if (!old.declaration().equals(item.declaration())) {
        audit(workspaceId, saved, Action.DECLARATION_UPDATED, item);
      }
    }
  }

  private void audit(UUID workspaceId, QuestionPack saved, Action action, Item item) {
    packs.audit(workspaceId, saved.id(), saved.updatedBy(), saved.updatedAt(), action, item);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Publication freezeReviewedDraft(
      UUID workspaceId, UUID packId, int reviewedDraftRevision, UUID reviewerId) {
    requirePlatform(workspaceId);
    QuestionPack draft =
        packs.find(workspaceId, packId, true).orElseThrow(QuestionPackService::notFound);
    requireRevision(draft, reviewedDraftRevision);
    return packs
        .publication(workspaceId, packId)
        .orElseGet(
            () -> {
              requireReview(draft);
              Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
              revalidate(workspaceId, draft, now);
              Publication snapshot =
                  new Publication(1, now, draft.verifiedSnapshot(reviewerId, now));
              packs.appendPublication(workspaceId, packId, snapshot);
              return snapshot;
            });
  }

  private void revalidate(UUID workspaceId, QuestionPack draft, Instant now) {
    requireItems(draft.items());
    List<ItemInput> selections =
        draft.items().stream()
            .map(
                item ->
                    new ItemInput(
                        item.questionId(),
                        item.version(),
                        item.declaration().rightsBasis().name(),
                        item.declaration().evidenceReference()))
            .toList();
    validateItems(workspaceId, draft.updatedBy(), selections, byQuestion(draft.items()), now);
  }

  private static void requireReview(QuestionPack draft) {
    if (draft.status() != QuestionPack.Status.REVIEW)
      throw conflict("PACK_NOT_IN_REVIEW", "Gói chưa được gửi duyệt.");
  }

  private static void requireItems(List<?> items) {
    if (items.isEmpty())
      throw new QuestionPackException(
          List.of(new Violation("/items", "PACK_ITEMS_REQUIRED", "Gói cần ít nhất một câu hỏi.")));
  }

  private static void requireRevision(QuestionPack draft, int expectedRevision) {
    if (draft.draftRevision() != expectedRevision)
      throw conflict(
          "PACK_DRAFT_REVISION_CONFLICT", "Bản nháp đã thay đổi. Hãy tải lại gói và thử lại.");
  }

  private static Map<UUID, Item> byQuestion(List<Item> items) {
    Map<UUID, Item> result = new HashMap<>();
    for (Item item : items) result.put(item.questionId(), item);
    return result;
  }

  private static String excerpt(String text) {
    int end = text.offsetByCodePoints(0, Math.min(240, text.codePointCount(0, text.length())));
    return text.substring(0, end);
  }

  private static QuestionPackException notFound() {
    return new QuestionPackException(
        Kind.NOT_FOUND, "PACK_NOT_FOUND", "Không tìm thấy bản nháp gói câu hỏi.");
  }

  private static QuestionPackException questionNotFound() {
    return new QuestionPackException(
        Kind.NOT_FOUND, "PACK_QUESTION_NOT_FOUND", "Không tìm thấy phiên bản câu hỏi.");
  }

  private static QuestionPackException conflict(String code, String message) {
    return new QuestionPackException(Kind.CONFLICT, code, message);
  }
}
