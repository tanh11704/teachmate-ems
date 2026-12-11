package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.command.SaveQuestionCommand;
import com.ems.teachmate.questionbank.application.command.TransitionQuestionCommand;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.port.out.QuestionSearchCriteria;
import com.ems.teachmate.questionbank.application.query.QuestionView;
import com.ems.teachmate.questionbank.application.service.QuestionConceptSelector;
import com.ems.teachmate.questionbank.application.service.QuestionHistoryRecorder;
import com.ems.teachmate.questionbank.application.service.QuestionMetadataService;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.exception.PublishedQuestionDeletionException;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.exception.QuestionNotFoundException;
import com.ems.teachmate.questionbank.domain.exception.QuestionVersionConflictException;
import com.ems.teachmate.questionbank.domain.exception.UnsupportedQuestionVisibilityException;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.service.QuestionDifficultyPolicyV1;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;

class QuestionOwnershipTests {
  private final QuestionStore questions = mock(QuestionStore.class);
  private final QuestionRevisionStore revisions = mock(QuestionRevisionStore.class);
  private final QuestionAuditStore audit = mock(QuestionAuditStore.class);
  private final QuestionDeletionStore deletions = mock(QuestionDeletionStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final TenantContext owner =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final TenantContext peer = new TenantContext(owner.tenantId(), UUID.randomUUID(), "test");
  private final QuestionMetadataService service =
      new QuestionMetadataService(
          questions,
          mock(AccountStore.class),
          rbac,
          mock(QuestionStatisticsStore.class),
          new QuestionDifficultyPolicyV1(30, 0.4, 0.7),
          audit,
          revisions,
          new QuestionHistoryRecorder(revisions, audit, deletions, mock(ConceptCatalog.class)),
          new QuestionConceptSelector(mock(ConceptCatalog.class)),
          mock(ConceptCatalog.class),
          mock(AccountLookupUseCase.class));

  @BeforeEach
  void permissions() {
    when(rbac.hasEffectivePermission(any(), any(), any())).thenReturn(true);
    when(questions.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void privateDetailsAndAuditAreHiddenFromPeers() {
    Question question = question(QuestionVisibility.PRIVATE);
    when(questions.findById(owner.tenantId(), question.id())).thenReturn(Optional.of(question));
    assertThatThrownBy(() -> service.get(peer, question.id()))
        .isInstanceOf(QuestionNotFoundException.class);
    assertThatThrownBy(() -> service.audit(peer, question.id()))
        .isInstanceOf(QuestionNotFoundException.class);
    verifyNoInteractions(audit, revisions);
    assertThat(service.get(owner, question.id()).id()).isEqualTo(question.id());
  }

  @ParameterizedTest
  @EnumSource(
      value = QuestionVisibility.class,
      names = {"ORGANIZATION", "PLATFORM"})
  void sharedReferencesAreReadableButOnlyAuthorCanEdit(QuestionVisibility visibility) {
    Question question = question(visibility);
    when(questions.findById(owner.tenantId(), question.id())).thenReturn(Optional.of(question));
    when(questions.findForUpdate(owner.tenantId(), question.id()))
        .thenReturn(Optional.of(question));
    assertThat(service.get(peer, question.id()).visibility()).isEqualTo(visibility);
    assertThatThrownBy(() -> service.update(command(peer, question.id(), visibility)))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verify(questions, never()).save(any());
    verifyNoInteractions(audit, revisions);
  }

  @Test
  void licensedContentIsHiddenWithoutMarketplaceEntitlementAndCannotBeSelfAssigned() {
    Question question = question(QuestionVisibility.LICENSED);
    when(questions.findById(owner.tenantId(), question.id())).thenReturn(Optional.of(question));
    assertThatThrownBy(() -> service.get(owner, question.id()))
        .isInstanceOf(QuestionNotFoundException.class);
    assertThatThrownBy(() -> service.create(command(owner, null, QuestionVisibility.LICENSED)))
        .isInstanceOf(UnsupportedQuestionVisibilityException.class);
    verify(questions, never()).save(any());
  }

  @Test
  void staleUpdateIsRejectedWithoutSavingOrAuditing() {
    Question question = question(QuestionVisibility.PRIVATE);
    when(questions.findForUpdate(owner.tenantId(), question.id()))
        .thenReturn(Optional.of(question));
    SaveQuestionCommand stale =
        command(owner, question.id(), QuestionVisibility.PRIVATE, question.version() - 1);
    assertThatThrownBy(() -> service.update(stale))
        .isInstanceOf(QuestionVersionConflictException.class);
    verify(questions, never()).save(any());
    verifyNoInteractions(audit, revisions);
  }

  @Test
  void searchCarriesAccountAndWorkspaceBoundariesBeforePagination() {
    when(questions.search(any())).thenReturn(new QuestionPage(List.of(), 0, 20, 0, 0, false));
    service.search(
        peer,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        QuestionVisibility.PRIVATE,
        false,
        0,
        20);
    ArgumentCaptor<QuestionSearchCriteria> criteria =
        ArgumentCaptor.forClass(QuestionSearchCriteria.class);
    verify(questions).search(criteria.capture());
    assertThat(criteria.getValue().accountId()).isEqualTo(peer.accountId());
    assertThat(criteria.getValue().workspaceId()).isEqualTo(owner.tenantId());
    assertThat(criteria.getValue().visibility()).isEqualTo(QuestionVisibility.PRIVATE);
  }

  @Test
  void savesNormalizedProvenanceAndAuditAtSuccessiveVersions() {
    QuestionView created = service.create(command(owner, null, null));
    assertThat(created.visibility()).isEqualTo(QuestionVisibility.PRIVATE);
    assertThat(created.version()).isEqualTo(1);
    assertThat(created.sourceDocument()).isEqualTo("Document");
    ArgumentCaptor<Question> snapshot = ArgumentCaptor.forClass(Question.class);
    verify(audit).append(snapshot.capture(), eq(owner.accountId()), eq("CREATED"));
    Question existing = snapshot.getValue();
    verify(revisions).append(existing, Map.of());
    when(questions.findForUpdate(owner.tenantId(), existing.id()))
        .thenReturn(Optional.of(existing));
    QuestionView updated =
        service.update(command(owner, existing.id(), QuestionVisibility.ORGANIZATION));
    assertThat(updated.version()).isEqualTo(2);
    assertThat(updated.visibility()).isEqualTo(QuestionVisibility.ORGANIZATION);
    assertThat(updated.authorId()).isEqualTo(owner.accountId());
    assertThat(updated.sourceExam()).isEqualTo("Exam");
    assertThat(updated.importBatch()).isEqualTo("Batch");
    assertThat(updated.sourcePage()).isEqualTo(7);
    verify(audit).append(snapshot.capture(), eq(owner.accountId()), eq("UPDATED"));
    assertThat(snapshot.getValue().version()).isEqualTo(2);
    assertThat(existing.version()).isEqualTo(1);
    verify(revisions).append(snapshot.getValue(), Map.of());
  }

  @Test
  void deniedPermissionPreventsReadsWritesAndAudit() {
    when(rbac.hasEffectivePermission(any(), any(), any())).thenReturn(false);
    assertThatThrownBy(() -> service.create(command(owner, null, QuestionVisibility.PRIVATE)))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(() -> service.audit(owner, UUID.randomUUID()))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verifyNoInteractions(questions, audit, revisions);
  }

  @ParameterizedTest
  @EnumSource(QuestionVisibility.class)
  void visibilityPolicyDistinguishesAuthorAndWorkspacePeer(QuestionVisibility visibility) {
    Question question = question(visibility);
    assertThat(question.isReadableBy(owner.accountId()))
        .isEqualTo(visibility != QuestionVisibility.LICENSED);
    assertThat(question.isReadableBy(peer.accountId()))
        .isEqualTo(
            visibility == QuestionVisibility.ORGANIZATION
                || visibility == QuestionVisibility.PLATFORM);
  }

  @Test
  void deletionRequiresOriginalAuthorMatchingVersionAndNoPublication() {
    Question shared = question(QuestionVisibility.ORGANIZATION);
    when(questions.findForUpdate(owner.tenantId(), shared.id())).thenReturn(Optional.of(shared));
    assertThatThrownBy(() -> service.delete(peer, shared.id(), shared.version()))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(() -> service.delete(owner, shared.id(), shared.version() - 1))
        .isInstanceOf(QuestionVersionConflictException.class);
    when(revisions.hasPublications(owner.tenantId(), shared.id())).thenReturn(true);
    assertThatThrownBy(() -> service.delete(owner, shared.id(), shared.version()))
        .isInstanceOf(PublishedQuestionDeletionException.class);
    verify(questions, never()).delete(any());
    when(revisions.hasPublications(owner.tenantId(), shared.id())).thenReturn(false);
    service.delete(owner, shared.id(), shared.version());
    verify(questions).delete(shared);
  }

  @Test
  void createsDraftAndCannotSetPlatformWithoutPublishPermission() {
    assertThat(service.create(command(owner, null, QuestionVisibility.PRIVATE)).lifecycle())
        .isEqualTo(QuestionLifecycle.DRAFT);
    clearInvocations(questions, audit, revisions);
    when(rbac.hasEffectivePermission(any(), any(), eq("CONTENT_PUBLISH"))).thenReturn(false);
    assertThatThrownBy(() -> service.create(command(owner, null, QuestionVisibility.PLATFORM)))
        .isInstanceOf(PlatformVisibilityForbiddenException.class);
    assertThatThrownBy(
            () -> service.update(command(owner, UUID.randomUUID(), QuestionVisibility.PLATFORM)))
        .isInstanceOf(PlatformVisibilityForbiddenException.class);
    verifyNoInteractions(questions, audit, revisions);
  }

  @Test
  void transitionRejectsMissingMetadataStaleVersionAndNonAuthor() {
    Question draft = question(QuestionVisibility.PRIVATE);
    when(questions.findForUpdate(owner.tenantId(), draft.id())).thenReturn(Optional.of(draft));
    assertThatThrownBy(
            () ->
                service.transition(
                    new TransitionQuestionCommand(owner, draft.id(), QuestionLifecycle.READY, 1)))
        .isInstanceOf(QuestionMetadataIncompleteException.class);
    assertThatThrownBy(
            () ->
                service.transition(
                    new TransitionQuestionCommand(owner, draft.id(), QuestionLifecycle.READY, 2)))
        .isInstanceOf(QuestionVersionConflictException.class);
    Question shared = question(QuestionVisibility.ORGANIZATION);
    when(questions.findForUpdate(owner.tenantId(), shared.id())).thenReturn(Optional.of(shared));
    assertThatThrownBy(
            () ->
                service.transition(
                    new TransitionQuestionCommand(peer, shared.id(), QuestionLifecycle.REVIEW, 1)))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(
            () ->
                service.transition(
                    new TransitionQuestionCommand(peer, draft.id(), QuestionLifecycle.READY, 1)))
        .isInstanceOf(QuestionNotFoundException.class);
    verify(questions, never()).save(any());
    verifyNoInteractions(audit, revisions);
  }

  @Test
  void successfulTransitionBumpsVersionAndRecordsAuditAndImmutableRevision() {
    Question draft = completeQuestion(QuestionVisibility.PRIVATE);
    when(questions.findForUpdate(owner.tenantId(), draft.id())).thenReturn(Optional.of(draft));
    QuestionView result =
        service.transition(
            new TransitionQuestionCommand(owner, draft.id(), QuestionLifecycle.READY, 1));
    assertThat(result.version()).isEqualTo(2);
    assertThat(result.lifecycle()).isEqualTo(QuestionLifecycle.READY);
    ArgumentCaptor<Question> saved = ArgumentCaptor.forClass(Question.class);
    verify(audit)
        .appendTransition(saved.capture(), eq(owner.accountId()), eq(QuestionLifecycle.DRAFT));
    verify(revisions).append(saved.getValue(), Map.of());
    assertThat(draft.lifecycle()).isEqualTo(QuestionLifecycle.DRAFT);
    assertThat(draft.version()).isEqualTo(1);
  }

  @Test
  void readySavePreservesStateAndCannotLoseMetadataOrChangeOwnershipFamily() {
    Question ready =
        completeQuestion(QuestionVisibility.PRIVATE)
            .transitionTo(QuestionLifecycle.READY, Instant.now());
    when(questions.findForUpdate(owner.tenantId(), ready.id())).thenReturn(Optional.of(ready));
    assertThatThrownBy(
            () -> service.update(command(owner, ready.id(), QuestionVisibility.PRIVATE, 2)))
        .isInstanceOf(QuestionMetadataIncompleteException.class);
    assertThatThrownBy(
            () -> service.update(command(owner, ready.id(), QuestionVisibility.ORGANIZATION, 2)))
        .isInstanceOf(QuestionLifecycleConflictException.class);
    SaveQuestionCommand valid = completeCommand(ready.id(), 2);
    QuestionView saved = service.update(valid);
    assertThat(saved.lifecycle()).isEqualTo(QuestionLifecycle.READY);
    assertThat(saved.version()).isEqualTo(3);
    verify(audit).append(any(), eq(owner.accountId()), eq("UPDATED"));
  }

  @Test
  void archivedAndReviewedSharedContentIsReadOnly() {
    for (QuestionVisibility visibility :
        List.of(
            QuestionVisibility.PRIVATE,
            QuestionVisibility.ORGANIZATION,
            QuestionVisibility.PLATFORM)) {
      Question archived =
          question(visibility).transitionTo(QuestionLifecycle.ARCHIVED, Instant.now());
      when(questions.findForUpdate(owner.tenantId(), archived.id()))
          .thenReturn(Optional.of(archived));
      assertThatThrownBy(() -> service.update(command(owner, archived.id(), visibility, 2)))
          .isInstanceOf(QuestionLifecycleConflictException.class);
      assertThatThrownBy(() -> service.delete(owner, archived.id(), 2))
          .isInstanceOf(QuestionLifecycleConflictException.class);
    }
    for (QuestionVisibility visibility :
        List.of(QuestionVisibility.ORGANIZATION, QuestionVisibility.PLATFORM)) {
      for (QuestionLifecycle state :
          List.of(QuestionLifecycle.REVIEW, QuestionLifecycle.APPROVED)) {
        Question reviewed = question(visibility).transitionTo(state, Instant.now());
        when(questions.findForUpdate(owner.tenantId(), reviewed.id()))
            .thenReturn(Optional.of(reviewed));
        assertThatThrownBy(() -> service.update(command(owner, reviewed.id(), visibility, 2)))
            .isInstanceOf(QuestionLifecycleConflictException.class);
        assertThatThrownBy(() -> service.delete(owner, reviewed.id(), 2))
            .isInstanceOf(QuestionLifecycleConflictException.class);
      }
    }
    verify(questions, never()).save(any());
    verify(questions, never()).delete(any());
    verifyNoInteractions(audit, deletions);
  }

  @Test
  void platformApprovalRequiresReviewPermissionAndDifferentReviewerButNotPublish() {
    Question review =
        completeQuestion(QuestionVisibility.PLATFORM)
            .transitionTo(QuestionLifecycle.REVIEW, Instant.now());
    when(questions.findForUpdate(owner.tenantId(), review.id())).thenReturn(Optional.of(review));
    assertThatThrownBy(
            () ->
                service.transition(
                    new TransitionQuestionCommand(
                        owner, review.id(), QuestionLifecycle.APPROVED, 2)))
        .isInstanceOf(QuestionAccessDeniedException.class);
    when(rbac.hasEffectivePermission(any(), any(), eq("CONTENT_REVIEW"))).thenReturn(false);
    assertThatThrownBy(
            () ->
                service.transition(
                    new TransitionQuestionCommand(
                        peer, review.id(), QuestionLifecycle.APPROVED, 2)))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verify(questions, never()).save(any());
    when(rbac.hasEffectivePermission(any(), any(), eq("CONTENT_REVIEW"))).thenReturn(true);
    when(rbac.hasEffectivePermission(any(), any(), eq("CONTENT_PUBLISH"))).thenReturn(false);
    assertThat(
            service
                .transition(
                    new TransitionQuestionCommand(peer, review.id(), QuestionLifecycle.APPROVED, 2))
                .lifecycle())
        .isEqualTo(QuestionLifecycle.APPROVED);
  }

  @Test
  void legacyPlatformCannotBeSavedByUnprivilegedAuthorWhenVisibilityOmitted() {
    Question existing = question(QuestionVisibility.PLATFORM);
    when(questions.findForUpdate(owner.tenantId(), existing.id()))
        .thenReturn(Optional.of(existing));
    when(rbac.hasEffectivePermission(any(), any(), eq("CONTENT_PUBLISH"))).thenReturn(false);
    assertThatThrownBy(() -> service.update(command(owner, existing.id(), null)))
        .isInstanceOf(PlatformVisibilityForbiddenException.class);
    assertThatThrownBy(
            () ->
                service.transition(
                    new TransitionQuestionCommand(
                        owner, existing.id(), QuestionLifecycle.REVIEW, 1)))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verify(questions, never()).save(any());
    verifyNoInteractions(audit, revisions);
  }

  @ParameterizedTest
  @EnumSource(
      value = QuestionVisibility.class,
      names = {"ORGANIZATION", "PLATFORM"})
  void sharedArchivePermissionDependsOnOwnershipNotAuthorship(QuestionVisibility visibility) {
    Question approved =
        question(visibility).transitionTo(QuestionLifecycle.APPROVED, Instant.now());
    when(questions.findForUpdate(owner.tenantId(), approved.id()))
        .thenReturn(Optional.of(approved));
    String required =
        visibility == QuestionVisibility.ORGANIZATION ? "CONTENT_REVIEW" : "CONTENT_PUBLISH";
    when(rbac.hasEffectivePermission(any(), any(), eq(required))).thenReturn(false);
    assertThatThrownBy(
            () ->
                service.transition(
                    new TransitionQuestionCommand(
                        owner, approved.id(), QuestionLifecycle.ARCHIVED, 2)))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verify(questions, never()).save(any());
    verifyNoInteractions(audit, revisions);
    when(rbac.hasEffectivePermission(any(), any(), eq("CONTENT_AUTHOR"))).thenReturn(false);
    when(rbac.hasEffectivePermission(any(), any(), eq("CONTENT_REVIEW")))
        .thenReturn(visibility == QuestionVisibility.ORGANIZATION);
    when(rbac.hasEffectivePermission(any(), any(), eq("CONTENT_PUBLISH")))
        .thenReturn(visibility == QuestionVisibility.PLATFORM);
    QuestionView archived =
        service.transition(
            new TransitionQuestionCommand(peer, approved.id(), QuestionLifecycle.ARCHIVED, 2));
    assertThat(archived.lifecycle()).isEqualTo(QuestionLifecycle.ARCHIVED);
    assertThat(archived.version()).isEqualTo(3);
    verify(audit).appendTransition(any(), eq(peer.accountId()), eq(QuestionLifecycle.APPROVED));
  }

  private SaveQuestionCommand completeCommand(UUID id, int version) {
    SaveQuestionCommand c = command(owner, id, QuestionVisibility.PRIVATE, version);
    return new SaveQuestionCommand(
        c.tenant(),
        c.questionId(),
        c.content(),
        c.type(),
        c.answerItems(),
        c.shortAnswer(),
        c.shortAnswerMaxLength(),
        c.gradingGuide(),
        c.subject(),
        c.expectedTimeSeconds(),
        c.cognitiveLevel(),
        c.visibility(),
        c.source(),
        c.sourceDocument(),
        c.sourceVersion(),
        c.sourceExam(),
        c.importBatch(),
        c.sourcePage(),
        c.expectedVersion(),
        List.of(),
        null,
        null);
  }

  private Question completeQuestion(QuestionVisibility visibility) {
    Question q = question(visibility);
    return new Question(
        q.id(),
        q.workspaceId(),
        q.authorId(),
        q.content(),
        q.type(),
        q.answerItems(),
        q.shortAnswer(),
        q.shortAnswerMaxLength(),
        q.gradingGuide(),
        q.subject(),
        q.expectedTimeSeconds(),
        q.cognitiveLevel(),
        q.lifecycle(),
        q.visibility(),
        q.source(),
        q.sourceDocument(),
        q.sourceVersion(),
        q.sourceExam(),
        q.importBatch(),
        q.sourcePage(),
        q.version(),
        List.of(),
        List.of(new QuestionConceptMapping(UUID.randomUUID(), false)),
        q.createdAt(),
        q.updatedAt());
  }

  @ParameterizedTest
  @EnumSource(
      value = QuestionLifecycle.class,
      names = {"DRAFT", "READY", "REVIEW", "APPROVED"})
  void updateWithoutLifecyclePreservesCurrentLifecycle(QuestionLifecycle lifecycle) {
    Question draft = completeQuestion(QuestionVisibility.PRIVATE);
    Question existing =
        lifecycle == QuestionLifecycle.DRAFT ? draft : draft.transitionTo(lifecycle, Instant.now());
    when(questions.findForUpdate(owner.tenantId(), existing.id()))
        .thenReturn(Optional.of(existing));

    QuestionView view = service.update(completeCommand(existing.id(), existing.version()));

    assertThat(view.lifecycle()).isEqualTo(lifecycle);
    assertThat(view.version()).isEqualTo(existing.version() + 1);
    ArgumentCaptor<Question> snapshot = ArgumentCaptor.forClass(Question.class);
    verify(questions).save(snapshot.capture());
    assertThat(snapshot.getValue().lifecycle()).isEqualTo(lifecycle);
    verify(audit).append(snapshot.getValue(), owner.accountId(), "UPDATED");
    verify(revisions).append(snapshot.getValue(), Map.of());
  }

  private Question question(QuestionVisibility visibility) {
    Instant now = Instant.now();
    return new Question(
        UUID.randomUUID(),
        owner.tenantId(),
        owner.accountId(),
        "Content",
        QuestionType.ESSAY,
        List.of(),
        null,
        null,
        "Guide",
        "Subject",
        60,
        CognitiveLevel.NHAN_BIET,
        QuestionLifecycle.DRAFT,
        visibility,
        "Source",
        "Document",
        "source-v1",
        "Exam",
        "Batch",
        7,
        1,
        List.of(),
        List.of(),
        now,
        now);
  }

  private SaveQuestionCommand command(
      TenantContext tenant, UUID id, QuestionVisibility visibility) {
    return command(tenant, id, visibility, id == null ? null : 1);
  }

  private SaveQuestionCommand command(
      TenantContext tenant, UUID id, QuestionVisibility visibility, Integer expectedVersion) {
    return new SaveQuestionCommand(
        tenant,
        id,
        "Content",
        QuestionType.ESSAY,
        List.of(),
        null,
        null,
        "Guide",
        "Subject",
        60,
        CognitiveLevel.NHAN_BIET,
        visibility,
        " Source ",
        " Document ",
        " source-v1 ",
        " Exam ",
        " Batch ",
        7,
        expectedVersion,
        List.of(),
        List.of(),
        null);
  }
}
