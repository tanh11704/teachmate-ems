package com.ems.teachmate.attempt.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.in.AttemptStartSource;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource.PublicationDetails;
import com.ems.teachmate.assessment.application.service.AttemptPolicyService;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import com.ems.teachmate.assessment.domain.model.AssessmentType;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import com.ems.teachmate.assessment.domain.model.RepetitionPolicy;
import com.ems.teachmate.attempt.application.port.in.AttemptResults;
import com.ems.teachmate.attempt.application.port.in.AttemptResults.StudentResult;
import com.ems.teachmate.attempt.application.port.in.SubmitAttempt.Receipt;
import com.ems.teachmate.attempt.application.port.out.AttemptGradingKeys;
import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.application.port.out.AttemptSubmissionStore;
import com.ems.teachmate.attempt.application.port.out.AttemptSubmissionStore.Submission;
import com.ems.teachmate.attempt.application.port.out.FeedbackReleaseStore;
import com.ems.teachmate.attempt.application.port.out.FeedbackReleaseStore.Release;
import com.ems.teachmate.attempt.domain.model.AnswerValue;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptScore;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.attempt.domain.model.GradingKey;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.attempt.domain.model.ItemResult;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AttemptResultServiceTests {
  private static final Instant SUBMITTED = Instant.parse("2026-12-13T08:00:00Z");
  private static final Instant OPENS = SUBMITTED.minusSeconds(100);
  private static final Instant CLOSES = SUBMITTED.plusSeconds(100);
  private final UUID workspace = UUID.randomUUID();
  private final TenantContext tenant = new TenantContext(workspace, UUID.randomUUID(), "tm67-unit");
  private final Attempt attempt =
      new Attempt(
          UUID.randomUUID(),
          workspace,
          UUID.randomUUID(),
          UUID.randomUUID(),
          UUID.randomUUID(),
          1,
          1,
          tenant.accountId(),
          1,
          1,
          AttemptStatus.SUBMITTED,
          OPENS,
          CLOSES,
          OPENS,
          CLOSES,
          0,
          false,
          false,
          null,
          0);
  private final OwnedAttemptLoader owned = mock(OwnedAttemptLoader.class);
  private final AttemptStore attempts = mock(AttemptStore.class);
  private final AttemptScoreStore scores = mock(AttemptScoreStore.class);
  private final AttemptSubmissionStore submissions = mock(AttemptSubmissionStore.class);
  private final AttemptStartSource source = mock(AttemptStartSource.class);
  private final FeedbackReleaseStore releases = mock(FeedbackReleaseStore.class);
  private final AttemptSnapshotReader snapshots = mock(AttemptSnapshotReader.class);
  private final AttemptGradingKeys keys = mock(AttemptGradingKeys.class);
  private final UUID questionId = UUID.randomUUID();

  @BeforeEach
  void setup() {
    when(owned.load(tenant, attempt.id())).thenReturn(attempt);
    when(submissions.find(attempt))
        .thenReturn(
            Optional.of(
                new Submission(
                    UUID.randomUUID(),
                    "hash",
                    new Receipt(attempt.id(), SUBMITTED, tenant.correlationId()))));
    when(source.publicationDetails(workspace, attempt.publicationId()))
        .thenReturn(Optional.of(new PublicationDetails("Bài luyện", AssessmentType.HOMEWORK)));
    score(
        new ItemResult(
            1,
            questionId,
            1,
            QuestionType.SHORT_ANSWER,
            new AnswerValue.ShortTextAnswer("02"),
            "2",
            ItemOutcome.CORRECT,
            BigDecimal.ONE,
            BigDecimal.ONE));
  }

  @ParameterizedTest
  @EnumSource(FeedbackDetailLevel.class)
  void projectsOnlyPermittedFieldsAndLoadsKeysOnlyAtFullDetail(FeedbackDetailLevel level) {
    policy(FeedbackReleaseMode.AFTER_FINAL_SUBMISSION, level);
    AttemptItem pinned = new AttemptItem(1, questionId, 1, BigDecimal.ONE, List.of());
    AttemptQuestionContent question =
        new AttemptQuestionContent(
            questionId, 1, "Tính tổng.", QuestionType.SHORT_ANSWER, List.of(), 4, 60);
    when(attempts.items(attempt)).thenReturn(List.of(pinned));
    when(snapshots.question(tenant, attempt, questionId, 1)).thenReturn(question);
    when(snapshots.reorder(pinned, question)).thenReturn(question);
    when(keys.forSubmittedAttemptAt(tenant, attempt, questionId, 1))
        .thenReturn(new GradingKey(QuestionType.SHORT_ANSWER, null, Map.of(), "2", null));

    StudentResult result = service(SUBMITTED).forStudent(tenant, attempt.id());
    assertThat(result.feedback().detailLevel()).isEqualTo(level);
    assertThat(result.score().total()).isEqualByComparingTo("1");
    if (level == FeedbackDetailLevel.SCORE_ONLY) {
      assertThat(result.items()).isNull();
      verifyNoInteractions(attempts, snapshots, keys);
    } else {
      assertThat(result.items()).hasSize(1);
      assertThat(result.items().getFirst().studentAnswer().text()).isEqualTo("02");
      if (level == FeedbackDetailLevel.FULL_EXPLANATION) {
        assertThat(result.items().getFirst().correctAnswer().text()).isEqualTo("2");
      } else {
        assertThat(result.items().getFirst().correctAnswer()).isNull();
        verifyNoInteractions(keys);
      }
    }
  }

  @Test
  void manualReleaseMustExistAndWindowMustBeClosed() {
    policy(FeedbackReleaseMode.MANUAL_RELEASE, FeedbackDetailLevel.SCORE_ONLY);
    assertThat(service(CLOSES).forStudent(tenant, attempt.id()).feedback().available()).isFalse();
    when(releases.find(workspace, attempt.assignmentId()))
        .thenReturn(Optional.of(new Release(SUBMITTED, UUID.randomUUID(), "tm67-manual")));
    assertThat(service(CLOSES.minusNanos(1)).forStudent(tenant, attempt.id()).score()).isNull();
    assertThat(service(CLOSES).forStudent(tenant, attempt.id()).score()).isNotNull();
    verifyNoInteractions(keys);
  }

  @Test
  void pendingOrHistoricalReceiptNeverLoadsAnswersOrReturnsPoints() {
    policy(FeedbackReleaseMode.AFTER_WINDOW_CLOSE, FeedbackDetailLevel.FULL_EXPLANATION);
    score(
        new ItemResult(
            1,
            questionId,
            1,
            QuestionType.ESSAY,
            null,
            null,
            ItemOutcome.PENDING_MANUAL_REVIEW,
            null,
            BigDecimal.ONE));
    StudentResult pending = service(CLOSES).forStudent(tenant, attempt.id());
    assertThat(pending.submittedAt()).isEqualTo(SUBMITTED);
    assertThat(pending.feedback().lockedReason())
        .isEqualTo(AttemptResults.LockedReason.PENDING_MANUAL_REVIEW);
    assertThat(pending.items()).isNull();
    assertThat(pending.score()).isNull();

    when(scores.latest(workspace, attempt.id())).thenReturn(Optional.empty());
    StudentResult historical = service(CLOSES).forStudent(tenant, attempt.id());
    assertThat(historical.submittedAt()).isEqualTo(SUBMITTED);
    assertThat(historical.scoringStatus()).isNull();
    assertThat(historical.feedback().available()).isFalse();
    assertThat(historical.score()).isNull();
    verifyNoInteractions(attempts, snapshots, keys);
  }

  private void policy(FeedbackReleaseMode mode, FeedbackDetailLevel level) {
    AssessmentPolicy policy =
        new AssessmentPolicy(
            0, 1, mode, level, false, false, OPENS, CLOSES, 0, RepetitionPolicy.allowRepeat());
    when(source.policyVersion(workspace, attempt.assessmentId(), 1))
        .thenReturn(
            Optional.of(
                new PolicySnapshot(
                    attempt.assessmentId(), workspace, 1, policy, UUID.randomUUID(), OPENS)));
  }

  private void score(ItemResult result) {
    when(scores.latest(workspace, attempt.id()))
        .thenReturn(Optional.of(AttemptScore.of(attempt.id(), 1, SUBMITTED, List.of(result))));
  }

  private AttemptResultService service(Instant now) {
    return new AttemptResultService(
        owned,
        attempts,
        scores,
        submissions,
        source,
        new AttemptFeedbackGate(
            source, new AttemptPolicyService(Clock.fixed(now, ZoneOffset.UTC)), releases),
        snapshots,
        keys);
  }
}
