package com.ems.teachmate.assessment.domain.model;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AssessmentRevisionTests {
  private final UUID id = UUID.randomUUID();
  private final UUID workspace = UUID.randomUUID();
  private final UUID teacher = UUID.randomUUID();
  private final Instant now = Instant.parse("2026-10-17T01:00:00Z");
  private final AssessmentPolicy policy =
      new AssessmentPolicy(
          3600,
          1,
          FeedbackReleaseMode.AFTER_WINDOW_CLOSE,
          FeedbackDetailLevel.SCORE_ONLY,
          false,
          false,
          now,
          now.plusSeconds(7200),
          0);

  @Test
  void draftNormalizesTitleAndOwnsItsInitialSnapshot() {
    Assessment draft = Assessment.draft(id, workspace, "  Đề Toán  ", policy, teacher, now);
    assertThat(draft.title()).isEqualTo("Đề Toán");
    assertThat(draft.policySnapshot())
        .isEqualTo(new PolicySnapshot(id, workspace, 1, policy, teacher, now));
  }

  @Test
  void immediateRetryKeepsVersionAndAuditWhileRevisionAppendsSnapshot() {
    Assessment original = Assessment.draft(id, workspace, "Đề Toán", policy, teacher, now);
    UUID editor = UUID.randomUUID();
    Assessment.Revision retryResult =
        original.revise(" Đề Toán ", 0, policy, editor, now.plusSeconds(60));
    assertThat(retryResult.changed()).isFalse();
    Assessment retry = retryResult.assessment();
    assertThat(retry).isEqualTo(original);
    assertThat(retry.policySnapshot().createdBy()).isEqualTo(teacher);
    assertThat(retry.policySnapshot().createdAt()).isEqualTo(now);
    Assessment.Revision revision =
        original.revise("Đề mới", 1, policy, editor, now.plusSeconds(120));
    assertThat(revision.changed()).isTrue();
    Assessment revised = revision.assessment();
    assertThat(revised.policySnapshot().version()).isEqualTo(2);
    assertThat(revised.policySnapshot().createdBy()).isEqualTo(editor);
    assertThat(revised.policySnapshot().createdAt()).isEqualTo(now.plusSeconds(120));
    assertThat(original.policySnapshot().version()).isEqualTo(1);
    assertThat(original.title()).isEqualTo("Đề Toán");
  }

  @Test
  void staleRevisionAndChangedRetryPayloadConflict() {
    Assessment original = Assessment.draft(id, workspace, "Đề Toán", policy, teacher, now);
    assertThatThrownBy(() -> original.revise("Đề khác", 0, policy, teacher, now))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.code()).isEqualTo("POLICY_VERSION_CONFLICT"));
    Assessment revised = original.revise("Đề mới", 1, policy, teacher, now).assessment();
    assertThatThrownBy(() -> revised.revise("Đề Toán", 0, policy, teacher, now))
        .isInstanceOf(AssessmentPolicyException.class);
  }

  @Test
  void rejectsForeignSnapshotsAndInvalidDraftsWithoutPersistence() {
    PolicySnapshot foreign = new PolicySnapshot(id, UUID.randomUUID(), 1, policy, teacher, now);
    assertThatThrownBy(() -> new Assessment(id, workspace, "Đề", foreign))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(() -> Assessment.draft(id, workspace, " ", policy, teacher, now))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(() -> Assessment.draft(id, workspace, "Đề", null, teacher, now))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(() -> new PolicySnapshot(id, workspace, 0, policy, teacher, now))
        .isInstanceOf(AssessmentPolicyException.class);
  }
}
