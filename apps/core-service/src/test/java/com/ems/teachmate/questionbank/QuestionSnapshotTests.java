package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.AssessmentAuthorizationFixture.Reference;
import com.ems.teachmate.questionbank.application.command.AssessmentSnapshotPermission;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.application.service.QuestionSnapshotService;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class QuestionSnapshotTests {
  private final QuestionStore questions = mock(QuestionStore.class);
  private final QuestionRevisionStore revisions = mock(QuestionRevisionStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final AssessmentAuthorizationFixture assessmentAccess =
      new AssessmentAuthorizationFixture();
  private final QuestionSnapshotService service =
      new QuestionSnapshotService(questions, revisions, rbac, assessmentAccess, Clock.systemUTC());
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final UUID id = UUID.randomUUID();

  @Test
  void correctionRequiresManageAndVisibleTargetAndOnlyRecordedKeysAreReadable() {
    UUID publication = UUID.randomUUID();
    Reference reviewer = context(publication, Set.of(AssessmentSnapshotPermission.GRADING_KEY));
    assertThatThrownBy(() -> service.correctionCandidate(reviewer.tenant(), publication, id, 2))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verifyNoInteractions(revisions);

    Reference manager = context(publication, Set.of(AssessmentSnapshotPermission.CORRECT_KEY));
    Question pinned = question(QuestionLifecycle.READY);
    Question privateTarget =
        new Question(
            id,
            tenant.tenantId(),
            UUID.randomUUID(),
            "Sửa nội dung",
            QuestionType.ESSAY,
            List.of(),
            null,
            null,
            "Hướng dẫn mới",
            "Ngữ văn",
            60,
            CognitiveLevel.VAN_DUNG,
            QuestionLifecycle.READY,
            QuestionVisibility.PRIVATE,
            null,
            null,
            null,
            null,
            null,
            null,
            2,
            List.of(),
            List.of(),
            Instant.now(),
            Instant.now());
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
    when(revisions.published(tenant.tenantId(), publication, id)).thenReturn(Optional.of(pinned));
    when(questions.findById(tenant.tenantId(), id)).thenReturn(Optional.of(pinned));
    when(revisions.find(tenant.tenantId(), id, 2)).thenReturn(Optional.of(privateTarget));
    assertThatThrownBy(() -> service.correctionCandidate(manager.tenant(), publication, id, 2))
        .isInstanceOf(QuestionNotFoundException.class);
    assertThatThrownBy(
            () -> service.recordCorrection(manager.tenant(), publication, id, 2, "Lý do"))
        .isInstanceOf(QuestionNotFoundException.class);
    verify(revisions, never())
        .recordCorrection(any(), any(), any(), anyInt(), anyInt(), any(), any(), any(), any());

    assertThat(service.gradingKeyAt(reviewer.tenant(), publication, null, id, 1).version())
        .isEqualTo(1);
    assertThatThrownBy(() -> service.gradingKeyAt(reviewer.tenant(), publication, null, id, 2))
        .isInstanceOf(QuestionNotFoundException.class);
  }

  private Question question(QuestionLifecycle state) {
    return question(state, "Hướng dẫn");
  }

  private Question question(QuestionLifecycle state, String guide) {
    return new Question(
        id,
        tenant.tenantId(),
        tenant.accountId(),
        "Nội dung",
        QuestionType.ESSAY,
        List.of(),
        null,
        null,
        guide,
        "Ngữ văn",
        60,
        CognitiveLevel.VAN_DUNG,
        state,
        QuestionVisibility.PRIVATE,
        null,
        null,
        null,
        null,
        null,
        null,
        1,
        List.of(),
        List.of(),
        Instant.now(),
        Instant.now());
  }

  private void allow() {
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
  }

  @Test
  void onlyReadyAndExpectedVersionCanBePinned() {
    allow();
    when(questions.findForUpdate(tenant.tenantId(), id))
        .thenReturn(Optional.of(question(QuestionLifecycle.DRAFT)));
    assertThatThrownBy(
            () ->
                service.publish(
                    tenant,
                    (context(UUID.randomUUID(), Set.of(AssessmentSnapshotPermission.PUBLISH)))
                        .assessmentId(),
                    id,
                    1))
        .isInstanceOf(QuestionNotReadyException.class);
    when(questions.findForUpdate(tenant.tenantId(), id))
        .thenReturn(Optional.of(question(QuestionLifecycle.READY)));
    assertThatThrownBy(
            () ->
                service.publish(
                    tenant,
                    (context(UUID.randomUUID(), Set.of(AssessmentSnapshotPermission.PUBLISH)))
                        .assessmentId(),
                    id,
                    2))
        .isInstanceOf(QuestionVersionConflictException.class);
    verifyNoInteractions(revisions);
    Question ready = question(QuestionLifecycle.READY);
    when(revisions.find(tenant.tenantId(), id, 1)).thenReturn(Optional.of(ready));
    UUID assessment = UUID.randomUUID();
    assertThat(
            service
                .publish(
                    tenant,
                    (context(assessment, Set.of(AssessmentSnapshotPermission.PUBLISH)))
                        .assessmentId(),
                    id,
                    1)
                .version())
        .isEqualTo(1);
    verify(revisions).pin(tenant.tenantId(), assessment, id, 1);
  }

  @Test
  void readyWithInvalidGradingConfigurationCannotPublish() {
    allow();
    when(questions.findForUpdate(tenant.tenantId(), id))
        .thenReturn(Optional.of(question(QuestionLifecycle.READY, null)));
    assertThatThrownBy(
            () ->
                service.publish(
                    tenant,
                    (context(UUID.randomUUID(), Set.of(AssessmentSnapshotPermission.PUBLISH)))
                        .assessmentId(),
                    id,
                    1))
        .isInstanceOf(InvalidQuestionAnswerException.class);
    verifyNoInteractions(revisions);
  }

  @Test
  void revokedPermissionDoesNotReadOrWriteHistory() {
    assertThatThrownBy(() -> service.revision(tenant, id, 1))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(
            () ->
                service.publish(
                    tenant,
                    (context(UUID.randomUUID(), Set.of(AssessmentSnapshotPermission.PUBLISH)))
                        .assessmentId(),
                    id,
                    1))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(() -> recordAttemptWithReference(context(UUID.randomUUID(), Set.of()), id))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verifyNoInteractions(questions, revisions);
  }

  @Test
  void missingTenantQuestionIsHiddenBeforeHistoryLookup() {
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
    assertThatThrownBy(() -> service.revision(tenant, id, 1))
        .isInstanceOf(QuestionNotFoundException.class);
    verifyNoInteractions(revisions);
  }

  private Reference context(UUID assessment, Set<AssessmentSnapshotPermission> permissions) {
    return assessmentAccess.grant(
        tenant.tenantId(), assessment, tenant.accountId(), UUID.randomUUID(), permissions);
  }

  @Test
  void assessmentGrantKeepsPrivatePublishedContentAvailableWithoutBankPermissions() {
    UUID assessment = UUID.randomUUID();
    when(revisions.published(tenant.tenantId(), assessment, id))
        .thenReturn(Optional.of(question(QuestionLifecycle.READY)));
    Reference student =
        context(assessment, Set.of(AssessmentSnapshotPermission.CONTENT_FOR_ATTEMPT));
    String content =
        JsonMapper.builder()
            .build()
            .writeValueAsString(
                service.contentForAttempt(
                    student.tenant(), student.assessmentId(), student.attemptId(), id));
    assertThat(content)
        .doesNotContain(
            "correct", "gradingGuide", "shortAnswer\"", "Hướng dẫn", "authorId", "source");
    assertThatThrownBy(
            () -> service.usageForAssessment(student.tenant(), student.assessmentId(), id, 0, 20))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(
            () ->
                service.contentForAttempt(
                    student.tenant(), student.assessmentId(), UUID.randomUUID(), id))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(() -> service.gradingKey(student.tenant(), student.assessmentId(), id))
        .isInstanceOf(QuestionAccessDeniedException.class);
    Reference grader =
        assessmentAccess.grant(
            tenant.tenantId(),
            assessment,
            UUID.randomUUID(),
            null,
            Set.of(AssessmentSnapshotPermission.GRADING_KEY));
    assertThat(service.gradingKey(grader.tenant(), grader.assessmentId(), id).gradingGuide())
        .isEqualTo("Hướng dẫn");
    verifyNoInteractions(rbac, questions);
  }

  @ParameterizedTest
  @EnumSource(QuestionType.class)
  void studentProjectionNeverSerializesGradingDataForAnyQuestionType(QuestionType type) {
    List<AnswerItem> options =
        type == QuestionType.MULTIPLE_CHOICE || type == QuestionType.TRUE_FALSE
            ? List.of(
                new AnswerItem("A", "Một", true),
                new AnswerItem("B", "Hai", false),
                new AnswerItem("C", "Ba", false),
                new AnswerItem("D", "Bốn", false))
            : List.of();
    Question snapshot =
        new Question(
            id,
            tenant.tenantId(),
            tenant.accountId(),
            "Nội dung",
            type,
            options,
            type == QuestionType.SHORT_ANSWER ? "123" : null,
            type == QuestionType.SHORT_ANSWER ? 4 : null,
            type == QuestionType.ESSAY ? "SECRET-GRADING" : null,
            "Môn học",
            60,
            CognitiveLevel.VAN_DUNG,
            QuestionLifecycle.READY,
            QuestionVisibility.PRIVATE,
            "PRIVATE-SOURCE",
            null,
            null,
            null,
            null,
            null,
            1,
            List.of(),
            List.of(),
            Instant.now(),
            Instant.now());
    JsonNode content =
        JsonMapper.builder().build().valueToTree(AttemptQuestionContent.from(snapshot));
    assertThat(content.has("shortAnswer")).isFalse();
    assertThat(content.has("gradingGuide")).isFalse();
    assertThat(content.has("source")).isFalse();
    assertThat(content.has("authorId")).isFalse();
    for (JsonNode option : content.path("answerItems")) assertThat(option.has("correct")).isFalse();
    assertThat(content.path("content").asString()).isEqualTo("Nội dung");
  }

  @Test
  void mismatchedPublicationContextIsRejectedBeforeBankAccess() {
    Reference foreign =
        assessmentAccess.grant(
            UUID.randomUUID(),
            UUID.randomUUID(),
            tenant.accountId(),
            null,
            Set.of(AssessmentSnapshotPermission.PUBLISH));
    assertThatThrownBy(() -> service.publish(tenant, (foreign).assessmentId(), id, 1))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verifyNoInteractions(rbac, questions, revisions);
  }

  @Test
  void attemptRecordingRequiresExplicitGrantAndBoundAttempt() {
    Reference missingAttempt =
        assessmentAccess.grant(
            tenant.tenantId(),
            UUID.randomUUID(),
            tenant.accountId(),
            null,
            Set.of(AssessmentSnapshotPermission.RECORD_ATTEMPT));
    assertThatThrownBy(
            () ->
                service.recordAttempt(
                    missingAttempt.tenant(),
                    missingAttempt.assessmentId(),
                    missingAttempt.attemptId(),
                    id))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(
            () -> contentForAttemptWithReference(context(UUID.randomUUID(), Set.of()), id))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verifyNoInteractions(revisions);
  }

  @Test
  void usageRequiresBankVisibilityAndValidPagination() {
    assertThatThrownBy(() -> service.usage(tenant, id, 1, -1, 20))
        .isInstanceOf(InvalidQuestionUsageQueryException.class);
    assertThatThrownBy(() -> service.usage(tenant, id, 1, 0, 101))
        .isInstanceOf(InvalidQuestionUsageQueryException.class);
    assertThatThrownBy(() -> service.usage(tenant, id, 1, 0, 20))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verifyNoInteractions(revisions);
  }

  @Test
  void privateHistoricalRevisionIsHiddenFromPeer() {
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
    Question own = question(QuestionLifecycle.READY);
    TenantContext peer = new TenantContext(tenant.tenantId(), UUID.randomUUID(), "test");
    when(rbac.hasEffectivePermission(peer.accountId(), peer.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
    when(questions.findById(tenant.tenantId(), id)).thenReturn(Optional.of(own));
    assertThatThrownBy(() -> service.revision(peer, id, 1))
        .isInstanceOf(QuestionNotFoundException.class);
    verifyNoInteractions(revisions);
  }

  private void recordAttemptWithReference(Reference reference, UUID questionId) {
    service.recordAttempt(
        reference.tenant(), reference.assessmentId(), reference.attemptId(), questionId);
  }

  private AttemptQuestionContent contentForAttemptWithReference(
      Reference reference, UUID questionId) {
    return service.contentForAttempt(
        reference.tenant(), reference.assessmentId(), reference.attemptId(), questionId);
  }
}
