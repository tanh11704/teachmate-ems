package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.port.out.*;
import com.ems.teachmate.questionbank.application.query.*;
import com.ems.teachmate.questionbank.application.query.SelectableQuestion.Eligibility;
import com.ems.teachmate.questionbank.application.service.QuestionSelectionService;
import com.ems.teachmate.questionbank.domain.exception.*;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class QuestionSelectionTests {
  private final QuestionStore questions = mock(QuestionStore.class);
  private final QuestionRevisionStore revisions = mock(QuestionRevisionStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final QuestionSelectionService service =
      new QuestionSelectionService(questions, revisions, rbac);
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final UUID id = UUID.randomUUID();
  private final QuestionVersionRef ref = new QuestionVersionRef(id, 1);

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
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
  }

  private Eligibility resolve() {
    return service.resolve(tenant, List.of(ref), Set.of(ref)).getFirst().eligibility();
  }

  @Test
  void readinessValidationMissingAndPermissions() {
    assertThatThrownBy(() -> resolve()).isInstanceOf(QuestionAccessDeniedException.class);
    allow();
    when(questions.findById(tenant.tenantId(), id)).thenReturn(Optional.empty());
    assertThat(resolve()).isEqualTo(Eligibility.NOT_FOUND);
    for (QuestionLifecycle lifecycle : QuestionLifecycle.values()) {
      Question q = question(lifecycle);
      when(questions.findById(tenant.tenantId(), id)).thenReturn(Optional.of(q));
      when(revisions.find(tenant.tenantId(), id, 1)).thenReturn(Optional.of(q));
      assertThat(resolve())
          .isEqualTo(
              lifecycle == QuestionLifecycle.READY ? Eligibility.ELIGIBLE : Eligibility.NOT_READY);
    }
    Question invalid = question(QuestionLifecycle.READY, "");
    when(revisions.find(tenant.tenantId(), id, 1)).thenReturn(Optional.of(invalid));
    assertThat(resolve()).isEqualTo(Eligibility.NOT_READY);
  }

  private Question changed(QuestionVisibility visibility) {
    Question q = question(QuestionLifecycle.READY);
    return q.updateMetadata(
        q.content(),
        q.type(),
        q.answerItems(),
        q.shortAnswer(),
        q.shortAnswerMaxLength(),
        q.gradingGuide(),
        q.subject(),
        q.expectedTimeSeconds(),
        q.cognitiveLevel(),
        visibility,
        null,
        null,
        null,
        null,
        null,
        null,
        q.concepts(),
        q.conceptMappings(),
        Instant.now());
  }

  @Test
  void licensedPrivateHistoryAndOutdatedReferences() {
    allow();
    Question ready = question(QuestionLifecycle.READY);
    when(questions.findById(tenant.tenantId(), id))
        .thenReturn(Optional.of(changed(QuestionVisibility.LICENSED)));
    assertThat(resolve()).isEqualTo(Eligibility.LICENSE_REQUIRED);
    when(questions.findById(tenant.tenantId(), id))
        .thenReturn(Optional.of(changed(QuestionVisibility.ORGANIZATION)));
    when(revisions.find(tenant.tenantId(), id, 1)).thenReturn(Optional.of(ready));
    assertThat(resolve()).isEqualTo(Eligibility.VERSION_OUTDATED);
    assertThat(service.resolve(tenant, List.of(ref), Set.of()).getFirst().eligibility())
        .isEqualTo(Eligibility.ELIGIBLE);
    TenantContext peer = new TenantContext(tenant.tenantId(), UUID.randomUUID(), "peer");
    when(rbac.hasEffectivePermission(peer.accountId(), peer.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
    assertThat(service.resolve(peer, List.of(ref), Set.of()).getFirst().eligibility())
        .isEqualTo(Eligibility.NOT_FOUND);
    when(questions.findById(tenant.tenantId(), id)).thenReturn(Optional.of(ready));
    assertThat(service.resolve(peer, List.of(ref), Set.of()).getFirst().eligibility())
        .isEqualTo(Eligibility.NOT_FOUND);
  }

  @Test
  void previewContainsNoAnswerKeys() {
    allow();
    Question ready = question(QuestionLifecycle.READY);
    when(questions.findById(tenant.tenantId(), id)).thenReturn(Optional.of(ready));
    when(revisions.find(tenant.tenantId(), id, 1)).thenReturn(Optional.of(ready));
    String json =
        JsonMapper.builder()
            .build()
            .writeValueAsString(service.resolve(tenant, List.of(ref), Set.of()));
    assertThat(json).doesNotContain("\"correct\"", "\"shortAnswer\"", "\"gradingGuide\"");
  }

  @Test
  void sharedQuestionsRequireApprovedLifecycle() {
    allow();
    for (QuestionVisibility visibility :
        List.of(QuestionVisibility.ORGANIZATION, QuestionVisibility.PLATFORM)) {
      for (QuestionLifecycle state :
          List.of(QuestionLifecycle.READY, QuestionLifecycle.REVIEW, QuestionLifecycle.APPROVED)) {
        Question candidate = changed(visibility).transitionTo(state, Instant.now());
        QuestionVersionRef selected = new QuestionVersionRef(id, candidate.version());
        when(questions.findById(tenant.tenantId(), id)).thenReturn(Optional.of(candidate));
        when(revisions.find(tenant.tenantId(), id, candidate.version()))
            .thenReturn(Optional.of(candidate));
        assertThat(
                service
                    .resolve(tenant, List.of(selected), Set.of(selected))
                    .getFirst()
                    .eligibility())
            .isEqualTo(
                state == QuestionLifecycle.APPROVED ? Eligibility.ELIGIBLE : Eligibility.NOT_READY);
      }
    }
  }
}
