package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase.AccountSummary;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import com.ems.teachmate.media.application.port.in.ProfileMediaUseCase;
import com.ems.teachmate.media.domain.exception.MediaAccessDeniedException;
import com.ems.teachmate.media.domain.model.MediaPurpose;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.DraftInput;
import com.ems.teachmate.questionbank.application.port.in.QuestionPackAuthoring.ItemInput;
import com.ems.teachmate.questionbank.application.port.out.QuestionPackStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionPackStore.Action;
import com.ems.teachmate.questionbank.application.port.out.QuestionPackStore.ReviewAction;
import com.ems.teachmate.questionbank.application.port.out.QuestionRevisionStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionStore;
import com.ems.teachmate.questionbank.application.service.QuestionPackService;
import com.ems.teachmate.questionbank.domain.exception.QuestionPackException;
import com.ems.teachmate.questionbank.domain.exception.QuestionPackException.Kind;
import com.ems.teachmate.questionbank.domain.exception.QuestionPackException.Violation;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionLifecycle;
import com.ems.teachmate.questionbank.domain.model.QuestionPack;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.DeclarationStatus;
import com.ems.teachmate.questionbank.domain.model.QuestionPack.Publication;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.access.AccessDeniedException;

class QuestionPackServiceTests {
  private static final Instant NOW = Instant.parse("2026-12-01T00:00:00Z");
  private final UUID workspace = UUID.randomUUID();
  private final UUID actor = UUID.randomUUID();
  private final UUID cover = UUID.randomUUID();
  private final TenantContext tenant = new TenantContext(workspace, actor, "tm-153");
  private final QuestionPackStore packs = mock(QuestionPackStore.class);
  private final QuestionStore questions = mock(QuestionStore.class);
  private final QuestionRevisionStore revisions = mock(QuestionRevisionStore.class);
  private final AccountLookupUseCase accounts = mock(AccountLookupUseCase.class);
  private final ProfileMediaUseCase media = mock(ProfileMediaUseCase.class);
  private final QuestionPackService service =
      new QuestionPackService(
          packs, questions, revisions, accounts, media, Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void authorize() {
    when(accounts.workspaceType(workspace)).thenReturn(Optional.of(WorkspaceType.PLATFORM));
    when(accounts.activeAccount(actor)).thenReturn(Optional.of(new AccountSummary(actor, "", "")));
    when(accounts.hasEffectivePermission(actor, workspace, "QUESTION_PACK_AUTHOR"))
        .thenReturn(true);
  }

  @ParameterizedTest
  @EnumSource(
      value = QuestionLifecycle.class,
      names = {"APPROVED", "PILOT", "CALIBRATED", "PRODUCTION"})
  void createPinsTheRequestedApprovedRevisionAndAuditsTheDeclaration(QuestionLifecycle lifecycle) {
    Question question = fixture(QuestionVisibility.PLATFORM, lifecycle, "Book", actor);
    when(questions.findForUpdate(workspace, question.id()))
        .thenReturn(Optional.of(question.transitionTo(lifecycle, NOW)));
    QuestionPack saved = service.create(tenant, input(selection(question, "REF-1")));
    assertThat(saved.status()).isEqualTo(QuestionPack.Status.DRAFT);
    assertThat(saved.coverMediaId()).isEqualTo(cover);
    assertThat(saved.items())
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.version()).isEqualTo(3);
              assertThat(item.provenance().source()).isEqualTo("Book");
              assertThat(item.declaration().status()).isEqualTo(DeclarationStatus.DECLARED);
              assertThat(item.declaration().declaredBy()).isEqualTo(actor);
              assertThat(item.declaration().declaredAt()).isEqualTo(NOW);
              assertThat(item.declaration().evidenceReference()).isEqualTo("REF-1");
              verify(packs).audit(workspace, saved.id(), actor, NOW, Action.ITEM_ADDED, item);
            });
    verify(revisions, never()).find(workspace, question.id(), 4);
    verify(packs).save(workspace, saved);
    verify(packs).auditDraft(workspace, saved, true);
    verify(media).requireAssignable(actor, workspace, cover, MediaPurpose.QUESTION_PACK_COVER);
  }

  @ParameterizedTest
  @EnumSource(
      value = QuestionVisibility.class,
      names = {"PRIVATE", "ORGANIZATION", "LICENSED"})
  void rejectsNonPlatformQuestionBeforeAnyWrite(QuestionVisibility visibility) {
    Question good = fixture(QuestionVisibility.PLATFORM, QuestionLifecycle.APPROVED, "Book", actor);
    Question invalid = fixture(visibility, QuestionLifecycle.APPROVED, "Book", actor);
    QuestionPackException error =
        catchThrowableOfType(
            QuestionPackException.class,
            () -> service.create(tenant, input(selection(good, "A"), selection(invalid, "B"))));
    assertThat(error.kind()).isEqualTo(Kind.VALIDATION);
    assertThat(error.errors()).extracting(Violation::field).containsExactly("/items/1/questionId");
    assertThat(error.errors())
        .extracting(Violation::code)
        .containsExactly("PACK_QUESTION_" + visibility);
    verifyNoInteractions(packs);
  }

  @ParameterizedTest
  @EnumSource(
      value = QuestionLifecycle.class,
      names = {"DRAFT", "REVIEW", "READY", "ARCHIVED", "RETIRED"})
  void rejectsStatesOutsideApprovedLifecycle(QuestionLifecycle lifecycle) {
    Question question = fixture(QuestionVisibility.PLATFORM, lifecycle, "Book", actor);
    QuestionPackException error =
        catchThrowableOfType(
            QuestionPackException.class,
            () -> service.create(tenant, input(selection(question, "REF"))));
    assertThat(error.errors())
        .extracting(Violation::code)
        .containsExactly("PACK_QUESTION_" + lifecycle);
    verifyNoInteractions(packs);
  }

  @Test
  void validatesEachRightsFieldAndUndeclaredSource() {
    Question question =
        fixture(QuestionVisibility.PLATFORM, QuestionLifecycle.APPROVED, " ", actor);
    QuestionPackException error =
        catchThrowableOfType(
            QuestionPackException.class,
            () -> service.create(tenant, input(new ItemInput(question.id(), 3, null, " "))));
    assertThat(error.errors())
        .extracting(Violation::code)
        .containsExactly(
            "PACK_QUESTION_PROVENANCE_UNDECLARED",
            "PACK_RIGHTS_BASIS_INVALID",
            "PACK_RIGHTS_EVIDENCE_INVALID");
    verifyNoInteractions(packs);
  }

  @Test
  void hidesPrivatePeerCrossTenantAndMissingRevisionWithSame404() {
    Question privatePeer =
        fixture(QuestionVisibility.PRIVATE, QuestionLifecycle.DRAFT, "Book", UUID.randomUUID());
    Question local =
        fixture(QuestionVisibility.PLATFORM, QuestionLifecycle.APPROVED, "Book", actor);
    for (ItemInput item :
        List.of(
            selection(privatePeer, "REF"),
            new ItemInput(UUID.randomUUID(), 3, "PLATFORM_AUTHORED", "REF"),
            new ItemInput(local.id(), 2, "PLATFORM_AUTHORED", "REF"))) {
      QuestionPackException error =
          catchThrowableOfType(
              QuestionPackException.class, () -> service.create(tenant, input(item)));
      assertThat(error.kind()).isEqualTo(Kind.NOT_FOUND);
      assertThat(error.code()).isEqualTo("PACK_QUESTION_NOT_FOUND");
    }
    verifyNoInteractions(packs);
    verify(revisions, never()).find(workspace, privatePeer.id(), privatePeer.version());
  }

  @Test
  void rejectsDuplicateStaleAndForeignCover() {
    Question question =
        fixture(QuestionVisibility.PLATFORM, QuestionLifecycle.APPROVED, "Book", actor);
    ItemInput selected = selection(question, "REF");
    assertThatThrownBy(() -> service.create(tenant, input(selected, selected)))
        .isInstanceOfSatisfying(
            QuestionPackException.class,
            error -> assertThat(error.code()).isEqualTo("PACK_QUESTION_DUPLICATE"));
    doThrow(new MediaAccessDeniedException())
        .when(media)
        .requireAssignable(actor, workspace, cover, MediaPurpose.QUESTION_PACK_COVER);
    assertThatThrownBy(() -> service.create(tenant, input(selected)))
        .isInstanceOfSatisfying(
            QuestionPackException.class,
            error ->
                assertThat(error.errors())
                    .extracting(Violation::code)
                    .containsExactly("PACK_COVER_INVALID"));
    verifyNoInteractions(packs);
  }

  @Test
  void otherAuthorsCanEditSharedDraftAndAuditOverwriteAndRemoval() {
    Question question =
        fixture(QuestionVisibility.PLATFORM, QuestionLifecycle.APPROVED, "Book", actor);
    QuestionPack original = service.create(tenant, input(selection(question, "OLD")));
    UUID editor = UUID.randomUUID();
    when(accounts.activeAccount(editor))
        .thenReturn(Optional.of(new AccountSummary(editor, "", "")));
    when(accounts.hasEffectivePermission(editor, workspace, "QUESTION_PACK_AUTHOR"))
        .thenReturn(true);
    TenantContext editorial = new TenantContext(workspace, editor, "tm-153");
    when(packs.find(workspace, original.id(), true)).thenReturn(Optional.of(original));
    QuestionPack updated =
        service.update(editorial, original.id(), 1, input(selection(question, "NEW")));
    assertThat(updated.createdBy()).isEqualTo(actor);
    assertThat(updated.updatedBy()).isEqualTo(editor);
    assertThat(updated.items().getFirst().declaration().declaredBy()).isEqualTo(editor);
    verify(packs)
        .audit(
            workspace,
            updated.id(),
            editor,
            NOW,
            Action.DECLARATION_UPDATED,
            updated.items().getFirst());
    when(packs.find(workspace, original.id(), true)).thenReturn(Optional.of(updated));
    assertThatThrownBy(() -> service.update(editorial, original.id(), 1, input()))
        .isInstanceOfSatisfying(
            QuestionPackException.class,
            error -> assertThat(error.code()).isEqualTo("PACK_DRAFT_REVISION_CONFLICT"));
    assertThat(service.update(editorial, original.id(), 2, input()).items()).isEmpty();
    verify(packs)
        .audit(
            workspace, updated.id(), editor, NOW, Action.ITEM_REMOVED, updated.items().getFirst());
    verify(media, times(1)).requireAssignable(any(), any(), any(), any());
  }

  @Test
  void freezesExactlyTheReviewedDraftAndHandlesRetryAfterQuestionChanges() {
    Question question =
        fixture(QuestionVisibility.PLATFORM, QuestionLifecycle.APPROVED, "Book", actor);
    QuestionPack draft = service.create(tenant, input(selection(question, "REF")));
    when(packs.find(workspace, draft.id(), true)).thenReturn(Optional.of(draft));
    UUID reviewer = UUID.randomUUID();
    assertThatThrownBy(() -> service.freezeReviewedDraft(workspace, draft.id(), 1, reviewer))
        .isInstanceOfSatisfying(
            QuestionPackException.class,
            error -> assertThat(error.code()).isEqualTo("PACK_NOT_IN_REVIEW"));
    QuestionPack review = service.submitForReview(tenant, draft.id(), 1);
    when(packs.find(workspace, draft.id(), true)).thenReturn(Optional.of(review));
    assertThatThrownBy(() -> service.freezeReviewedDraft(workspace, draft.id(), 2, reviewer))
        .isInstanceOfSatisfying(
            QuestionPackException.class,
            error -> assertThat(error.code()).isEqualTo("PACK_DRAFT_REVISION_CONFLICT"));
    Publication frozen = service.freezeReviewedDraft(workspace, draft.id(), 1, reviewer);
    assertThat(frozen.packVersion()).isEqualTo(1);
    assertThat(frozen.snapshot()).isEqualTo(review.verifiedSnapshot(reviewer, NOW));
    assertThat(frozen.snapshot().items().getFirst().declaration())
        .satisfies(
            declaration -> {
              assertThat(declaration.status()).isEqualTo(DeclarationStatus.VERIFIED);
              assertThat(declaration.verifiedBy()).isEqualTo(reviewer);
              assertThat(declaration.verifiedAt()).isEqualTo(NOW);
              assertThat(declaration.declaredBy()).isEqualTo(actor);
            });
    when(packs.publication(workspace, draft.id())).thenReturn(Optional.of(frozen));
    when(questions.findForUpdate(workspace, question.id())).thenReturn(Optional.empty());
    assertThat(service.freezeReviewedDraft(workspace, draft.id(), 1, reviewer)).isEqualTo(frozen);
    assertThatThrownBy(() -> service.update(tenant, draft.id(), 1, input()))
        .isInstanceOfSatisfying(
            QuestionPackException.class,
            error -> assertThat(error.code()).isEqualTo("PACK_ALREADY_PUBLISHED"));
    verify(packs).appendPublication(workspace, draft.id(), frozen);
  }

  @Test
  void submitAndReturnPreserveTheContentRevisionAndAuditEachTransitionOnce() {
    Question question =
        fixture(QuestionVisibility.PLATFORM, QuestionLifecycle.APPROVED, "Book", actor);
    QuestionPack draft = service.create(tenant, input(selection(question, "REF")));
    when(packs.find(workspace, draft.id(), true)).thenReturn(Optional.of(draft));
    assertThatThrownBy(() -> service.submitForReview(tenant, draft.id(), 2))
        .isInstanceOfSatisfying(
            QuestionPackException.class,
            error -> assertThat(error.code()).isEqualTo("PACK_DRAFT_REVISION_CONFLICT"));

    QuestionPack submitted = service.submitForReview(tenant, draft.id(), 1);
    assertThat(submitted.status()).isEqualTo(QuestionPack.Status.REVIEW);
    assertThat(submitted.submittedBy()).isEqualTo(actor);
    assertThat(submitted.submittedAt()).isEqualTo(NOW);
    assertThat(submitted.draftRevision()).isEqualTo(1);
    assertThat(submitted.items()).isEqualTo(draft.items());
    when(packs.find(workspace, draft.id(), true)).thenReturn(Optional.of(submitted));
    assertThat(service.submitForReview(tenant, draft.id(), 1)).isSameAs(submitted);
    assertThatThrownBy(() -> service.update(tenant, draft.id(), 1, input()))
        .isInstanceOfSatisfying(
            QuestionPackException.class,
            error -> assertThat(error.code()).isEqualTo("PACK_IN_REVIEW"));
    verify(packs).saveReviewState(workspace, submitted);
    verify(packs)
        .auditReview(workspace, draft.id(), actor, NOW, ReviewAction.REVIEW_SUBMITTED, 1, null);

    UUID reviewer = UUID.randomUUID();
    QuestionPack returned =
        service.returnToDraft(workspace, draft.id(), 1, reviewer, "Bổ sung hồ sơ");
    assertThat(returned.status()).isEqualTo(QuestionPack.Status.DRAFT);
    assertThat(returned.submittedBy()).isNull();
    assertThat(returned.submittedAt()).isNull();
    assertThat(returned.updatedBy()).isEqualTo(actor);
    assertThat(returned.draftRevision()).isEqualTo(1);
    verify(packs).saveReviewState(workspace, returned);
    verify(packs)
        .auditReview(
            workspace, draft.id(), reviewer, NOW, ReviewAction.REVIEW_RETURNED, 1, "Bổ sung hồ sơ");
  }

  @Test
  void submitRejectsEmptyAndNewlyIneligibleDrafts() {
    QuestionPack empty =
        new QuestionPack(
            UUID.randomUUID(),
            "Title",
            "Math",
            "Coverage",
            cover,
            "Terms",
            QuestionPack.Status.DRAFT,
            1,
            actor,
            actor,
            NOW,
            NOW,
            null,
            null,
            List.of());
    when(packs.find(workspace, empty.id(), true)).thenReturn(Optional.of(empty));
    assertThatThrownBy(() -> service.submitForReview(tenant, empty.id(), 1))
        .isInstanceOfSatisfying(
            QuestionPackException.class,
            error ->
                assertThat(error.errors())
                    .extracting(Violation::code)
                    .containsExactly("PACK_ITEMS_REQUIRED"));

    Question question =
        fixture(QuestionVisibility.PLATFORM, QuestionLifecycle.APPROVED, "Book", actor);
    QuestionPack draft = service.create(tenant, input(selection(question, "REF")));
    when(packs.find(workspace, draft.id(), true)).thenReturn(Optional.of(draft));
    when(questions.findForUpdate(workspace, question.id()))
        .thenReturn(Optional.of(question.transitionTo(QuestionLifecycle.RETIRED, NOW)));
    assertThatThrownBy(() -> service.submitForReview(tenant, draft.id(), 1))
        .isInstanceOfSatisfying(
            QuestionPackException.class,
            error ->
                assertThat(error.errors())
                    .extracting(Violation::code)
                    .containsExactly("PACK_QUESTION_RETIRED"));
    verify(packs, never()).saveReviewState(any(), any());
    verify(packs, never()).auditReview(any(), any(), any(), any(), any(), anyInt(), any());
  }

  @Test
  void deniesWrongWorkspaceAndRevokedEffectivePermission() {
    when(accounts.workspaceType(workspace)).thenReturn(Optional.of(WorkspaceType.ORGANIZATION));
    assertThatThrownBy(() -> service.create(tenant, input()))
        .isInstanceOf(AccessDeniedException.class);
    when(accounts.workspaceType(workspace)).thenReturn(Optional.of(WorkspaceType.PLATFORM));
    when(accounts.hasEffectivePermission(actor, workspace, "QUESTION_PACK_AUTHOR"))
        .thenReturn(false);
    assertThatThrownBy(() -> service.list(tenant, 0, 20)).isInstanceOf(AccessDeniedException.class);
    verifyNoInteractions(packs, questions, revisions, media);
  }

  private DraftInput input(ItemInput... items) {
    return new DraftInput("Title", "Math", "Coverage", cover, "Terms", List.of(items));
  }

  private static ItemInput selection(Question question, String evidence) {
    return new ItemInput(question.id(), question.version(), "PLATFORM_AUTHORED", evidence);
  }

  private Question fixture(
      QuestionVisibility visibility, QuestionLifecycle lifecycle, String source, UUID author) {
    Question question =
        new Question(
            UUID.randomUUID(),
            workspace,
            author,
            "Question",
            QuestionType.ESSAY,
            List.of(),
            null,
            null,
            "Guide",
            "Math",
            30,
            CognitiveLevel.VAN_DUNG,
            lifecycle,
            visibility,
            source,
            null,
            null,
            null,
            null,
            null,
            3,
            List.of(),
            List.of(),
            NOW,
            NOW);
    when(questions.findForUpdate(workspace, question.id())).thenReturn(Optional.of(question));
    when(revisions.find(workspace, question.id(), 3)).thenReturn(Optional.of(question));
    return question;
  }
}
