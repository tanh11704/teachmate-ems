package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.service.QuestionSnapshotService;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class QuestionSnapshotTests {
  private final QuestionStore questions = mock(QuestionStore.class);
  private final QuestionRevisionStore revisions = mock(QuestionRevisionStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final QuestionSnapshotService service =
      new QuestionSnapshotService(questions, revisions, rbac);
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final UUID id = UUID.randomUUID();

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
    assertThatThrownBy(() -> service.publish(tenant, UUID.randomUUID(), id, 1))
        .isInstanceOf(QuestionNotReadyException.class);
    when(questions.findForUpdate(tenant.tenantId(), id))
        .thenReturn(Optional.of(question(QuestionLifecycle.READY)));
    assertThatThrownBy(() -> service.publish(tenant, UUID.randomUUID(), id, 2))
        .isInstanceOf(QuestionVersionConflictException.class);
    verifyNoInteractions(revisions);
    Question ready = question(QuestionLifecycle.READY);
    when(revisions.find(tenant.tenantId(), id, 1)).thenReturn(Optional.of(ready));
    UUID assessment = UUID.randomUUID();
    assertThat(service.publish(tenant, assessment, id, 1)).isEqualTo(ready);
    verify(revisions).pin(tenant.tenantId(), assessment, id, 1);
  }

  @Test
  void readyWithInvalidGradingConfigurationCannotPublish() {
    allow();
    when(questions.findForUpdate(tenant.tenantId(), id))
        .thenReturn(Optional.of(question(QuestionLifecycle.READY, null)));
    assertThatThrownBy(() -> service.publish(tenant, UUID.randomUUID(), id, 1))
        .isInstanceOf(InvalidQuestionAnswerException.class);
    verifyNoInteractions(revisions);
  }

  @Test
  void revokedPermissionDoesNotReadOrWriteHistory() {
    assertThatThrownBy(() -> service.revision(tenant, id, 1))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(() -> service.publish(tenant, UUID.randomUUID(), id, 1))
        .isInstanceOf(QuestionAccessDeniedException.class);
    assertThatThrownBy(
            () -> service.recordAttempt(tenant, UUID.randomUUID(), UUID.randomUUID(), id))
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

  @Test
  void pinnedPrivateSnapshotRequiresItsAuthorBeforeReturningAnswersOrWritingUsage() {
    TenantContext peer = new TenantContext(tenant.tenantId(), UUID.randomUUID(), "test");
    UUID assessment = UUID.randomUUID();
    when(rbac.hasEffectivePermission(peer.accountId(), peer.tenantId(), "CONTENT_AUTHOR"))
        .thenReturn(true);
    when(revisions.published(peer.tenantId(), assessment, id))
        .thenReturn(Optional.of(question(QuestionLifecycle.READY)));
    assertThatThrownBy(() -> service.published(peer, assessment, id))
        .isInstanceOf(QuestionNotFoundException.class);
    assertThatThrownBy(() -> service.recordAttempt(peer, assessment, UUID.randomUUID(), id))
        .isInstanceOf(QuestionNotFoundException.class);
    verify(revisions, never()).recordAttempt(any(), any(), any(), any());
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
}
