package com.ems.teachmate.assessment.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.in.QuestionRepetitionSelection.RepetitionDecision;
import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.port.out.SelectionDecisionWriter.SelectionDecisionRecord;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class QuestionRepetitionServiceTests {
  private final AssessmentReader reader = mock(AssessmentReader.class);
  private final QuestionExposureHistory history = mock(QuestionExposureHistory.class);
  private final SelectionDecisionWriter writer = mock(SelectionDecisionWriter.class);
  private final Instant now = Instant.parse("2026-10-28T00:00:00Z");
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final UUID assessmentId = UUID.randomUUID();
  private final UUID studentId = UUID.randomUUID();
  private final QuestionRepetitionService service =
      new QuestionRepetitionService(reader, history, writer, Clock.fixed(now, ZoneOffset.UTC));

  @Test
  void loadsScopedSnapshotAndAppendsDecisionWithPolicyVersion() {
    UUID question = UUID.randomUUID();
    List<UUID> candidates = List.of(question);
    AssessmentPolicy policy =
        new AssessmentPolicy(
            3600,
            1,
            AssessmentPolicy.FeedbackReleaseMode.AFTER_WINDOW_CLOSE,
            AssessmentPolicy.FeedbackDetailLevel.SCORE_ONLY,
            false,
            false,
            now,
            now.plusSeconds(7200),
            0,
            new RepetitionPolicy(RepetitionPolicy.RepetitionMode.UNSEEN_ONLY, null, null, null));
    when(reader.snapshot(tenant, assessmentId, 3))
        .thenReturn(
            Optional.of(
                new PolicySnapshot(
                    assessmentId, tenant.tenantId(), 3, policy, tenant.accountId(), now)));
    when(history.find(tenant, studentId, candidates)).thenReturn(Map.of());
    RepetitionDecision decision = service.select(tenant, assessmentId, 3, studentId, candidates, 2);
    assertThat(decision.policyVersion()).isEqualTo(3);
    assertThat(decision.selection().shortfall()).isEqualTo(1);
    ArgumentCaptor<SelectionDecisionRecord> capture =
        ArgumentCaptor.forClass(SelectionDecisionRecord.class);
    verify(writer).append(eq(tenant), capture.capture());
    SelectionDecisionRecord saved = capture.getValue();
    assertThat(saved.id()).isEqualTo(decision.decisionId());
    assertThat(saved.policyVersion()).isEqualTo(3);
    assertThat(saved.assessmentId()).isEqualTo(assessmentId);
    assertThat(saved.studentAccountId()).isEqualTo(studentId);
    assertThat(saved.selection()).isEqualTo(decision.selection());
    assertThat(saved.decidedAt()).isEqualTo(now);
    verify(history).find(tenant, studentId, candidates);
  }

  @Test
  void hidesUnknownOrForeignVersionsBeforeReadingHistory() {
    when(reader.snapshot(tenant, assessmentId, 9)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.select(tenant, assessmentId, 9, studentId, List.of(), 1))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.code()).isEqualTo("ASSESSMENT_NOT_FOUND"));
    verifyNoInteractions(history, writer);
  }
}
