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
          0,
          com.ems.teachmate.assessment.domain.model.RepetitionPolicy.allowRepeat());

  @Test
  void repetitionRevisionAndRetryKeepOldSnapshotImmutable() {
    Assessment original =
        Assessment.draft(id, workspace, "Đề Toán", AssessmentType.QUIZ, policy, teacher, now);
    RepetitionPolicy unseen =
        new RepetitionPolicy(RepetitionPolicy.RepetitionMode.UNSEEN_ONLY, null, null, null);
    AssessmentPolicy changed =
        new AssessmentPolicy(
            policy.durationSeconds(),
            policy.maxAttempts(),
            policy.feedbackReleaseMode(),
            policy.feedbackDetailLevel(),
            policy.shuffleQuestions(),
            policy.shuffleAnswers(),
            policy.opensAt(),
            policy.closesAt(),
            policy.reconnectGraceSeconds(),
            unseen);
    Assessment revised =
        original.revise("Đề Toán", AssessmentType.QUIZ, 1, changed, teacher, now).assessment();
    assertThat(revised.policySnapshot().version()).isEqualTo(2);
    assertThat(revised.revise("Đề Toán", AssessmentType.QUIZ, 1, changed, teacher, now).changed())
        .isFalse();
    assertThat(original.policySnapshot().policy().repetition())
        .isEqualTo(RepetitionPolicy.allowRepeat());
    assertThat(revised.policySnapshot().policy().repetition()).isEqualTo(unseen);
    assertThat(PolicyWarning.evaluate(changed, now))
        .contains(PolicyWarning.UNSEEN_ONLY_MAY_REDUCE_COVERAGE);
  }

  @Test
  void draftNormalizesTitleAndOwnsItsInitialSnapshot() {
    Assessment draft =
        Assessment.draft(id, workspace, "  Đề Toán  ", AssessmentType.QUIZ, policy, teacher, now);
    assertThat(draft.type()).isEqualTo(AssessmentType.QUIZ);
    assertThat(draft.status()).isEqualTo(AssessmentStatus.DRAFT);
    assertThat(draft.ownerId()).isEqualTo(teacher);
    assertThat(draft.title()).isEqualTo("Đề Toán");
    assertThat(draft.policySnapshot())
        .isEqualTo(new PolicySnapshot(id, workspace, 1, policy, teacher, now));
  }

  @Test
  void immediateRetryKeepsVersionAndAuditWhileRevisionAppendsSnapshot() {
    Assessment original =
        Assessment.draft(id, workspace, "Đề Toán", AssessmentType.QUIZ, policy, teacher, now);
    UUID editor = UUID.randomUUID();
    Assessment.Revision retryResult =
        original.revise(" Đề Toán ", AssessmentType.QUIZ, 0, policy, editor, now.plusSeconds(60));
    assertThat(retryResult.changed()).isFalse();
    Assessment retry = retryResult.assessment();
    assertThat(retry).isEqualTo(original);
    assertThat(retry.policySnapshot().createdBy()).isEqualTo(teacher);
    assertThat(retry.policySnapshot().createdAt()).isEqualTo(now);
    Assessment.Revision revision =
        original.revise("Đề mới", AssessmentType.QUIZ, 1, policy, editor, now.plusSeconds(120));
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
    Assessment original =
        Assessment.draft(id, workspace, "Đề Toán", AssessmentType.QUIZ, policy, teacher, now);
    assertThatThrownBy(
            () -> original.revise("Đề khác", AssessmentType.QUIZ, 0, policy, teacher, now))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.code()).isEqualTo("POLICY_VERSION_CONFLICT"));
    Assessment revised =
        original.revise("Đề mới", AssessmentType.QUIZ, 1, policy, teacher, now).assessment();
    assertThatThrownBy(
            () -> revised.revise("Đề Toán", AssessmentType.QUIZ, 0, policy, teacher, now))
        .isInstanceOf(AssessmentPolicyException.class);
  }

  @Test
  void typeChangeRetainsPolicyAndOwnerAndParticipatesInRetryComparison() {
    Assessment original =
        Assessment.draft(id, workspace, "Đề", AssessmentType.QUIZ, policy, teacher, now);
    UUID editor = UUID.randomUUID();
    Assessment revised =
        original.revise("Đề", AssessmentType.HOMEWORK, 1, policy, editor, now).assessment();
    assertThat(revised.type()).isEqualTo(AssessmentType.HOMEWORK);
    assertThat(revised.ownerId()).isEqualTo(teacher);
    assertThat(revised.status()).isEqualTo(AssessmentStatus.DRAFT);
    assertThat(revised.policySnapshot().policy()).isEqualTo(policy);
    assertThat(revised.policySnapshot().version()).isEqualTo(2);
    assertThat(revised.revise("Đề", AssessmentType.HOMEWORK, 1, policy, editor, now).changed())
        .isFalse();
    assertThatThrownBy(() -> revised.revise("Đề", AssessmentType.MOCK, 1, policy, editor, now))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> assertThat(exception.code()).isEqualTo("POLICY_VERSION_CONFLICT"));
  }

  @Test
  void publishedAssessmentKeepsStatusAndOldSnapshotWhenRevised() {
    PolicySnapshot snapshot = new PolicySnapshot(id, workspace, 1, policy, teacher, now);
    Assessment published =
        new Assessment(
            id,
            workspace,
            "Đề",
            AssessmentType.QUIZ,
            AssessmentStatus.PUBLISHED,
            teacher,
            snapshot);
    assertThat(published.revise("Đề", AssessmentType.QUIZ, 0, policy, teacher, now).changed())
        .isFalse();
    Assessment revised =
        published.revise("Đề sửa", AssessmentType.QUIZ, 1, policy, teacher, now).assessment();
    assertThat(revised.status()).isEqualTo(AssessmentStatus.PUBLISHED);
    assertThat(revised.policySnapshot().version()).isEqualTo(2);
    assertThat(published.policySnapshot()).isEqualTo(snapshot);
  }

  @Test
  void requiresTypeStatusAndOwner() {
    PolicySnapshot snapshot = new PolicySnapshot(id, workspace, 1, policy, teacher, now);
    assertThatThrownBy(() -> Assessment.draft(id, workspace, "Đề", null, policy, teacher, now))
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class,
            exception -> {
              assertThat(exception.code()).isEqualTo("INVALID_ASSESSMENT_POLICY");
              assertThat(exception.field()).isEqualTo("type");
            });
    assertThatThrownBy(
            () -> new Assessment(id, workspace, "Đề", AssessmentType.QUIZ, null, teacher, snapshot))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () ->
                new Assessment(
                    id,
                    workspace,
                    "Đề",
                    AssessmentType.QUIZ,
                    AssessmentStatus.DRAFT,
                    null,
                    snapshot))
        .isInstanceOf(AssessmentPolicyException.class);
  }

  @Test
  void rejectsForeignSnapshotsAndInvalidDraftsWithoutPersistence() {
    PolicySnapshot foreign = new PolicySnapshot(id, UUID.randomUUID(), 1, policy, teacher, now);
    assertThatThrownBy(
            () ->
                new Assessment(
                    id,
                    workspace,
                    "Đề",
                    AssessmentType.QUIZ,
                    AssessmentStatus.DRAFT,
                    teacher,
                    foreign))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () -> Assessment.draft(id, workspace, " ", AssessmentType.QUIZ, policy, teacher, now))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(
            () -> Assessment.draft(id, workspace, "Đề", AssessmentType.QUIZ, null, teacher, now))
        .isInstanceOf(AssessmentPolicyException.class);
    assertThatThrownBy(() -> new PolicySnapshot(id, workspace, 0, policy, teacher, now))
        .isInstanceOf(AssessmentPolicyException.class);
  }
}
