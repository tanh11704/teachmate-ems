package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.AttemptPolicyEnforcement;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource.PublicationDetails;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackDetailLevel;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import com.ems.teachmate.assessment.domain.model.FeedbackFacts;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import com.ems.teachmate.attempt.application.port.in.AttemptResults;
import com.ems.teachmate.attempt.application.port.out.AttemptGradingKeys;
import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.application.port.out.AttemptSubmissionStore;
import com.ems.teachmate.attempt.application.port.out.FeedbackReleaseStore;
import com.ems.teachmate.attempt.application.port.out.FeedbackReleaseStore.Release;
import com.ems.teachmate.attempt.application.query.ResultAnswer;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptScore;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.attempt.domain.model.ItemResult;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import com.ems.teachmate.questionbank.application.query.AttemptQuestionContent;
import com.ems.teachmate.questionbank.domain.model.QuestionType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class AttemptResultService implements AttemptResults {
  private final OwnedAttemptLoader owned;
  private final AttemptStore attempts;
  private final AttemptScoreStore scores;
  private final AttemptSubmissionStore submissions;
  private final AttemptStartSource source;
  private final AttemptPolicyEnforcement enforcement;
  private final FeedbackReleaseStore releases;
  private final AttemptSnapshotReader snapshots;
  private final AttemptGradingKeys keys;

  @Override
  @Transactional(readOnly = true)
  public StudentResult forStudent(TenantContext tenant, UUID attemptId) {
    Attempt attempt = owned.load(tenant, attemptId);
    if (attempt.status() != AttemptStatus.SUBMITTED)
      throw new AttemptException(AttemptError.ATTEMPT_NOT_SUBMITTED);
    Instant submittedAt =
        submissions.find(attempt).orElseThrow(this::snapshotUnavailable).receipt().submittedAt();
    AttemptScore score = scores.latest(attempt.workspaceId(), attemptId).orElse(null);
    PolicySnapshot policy =
        source
            .policyVersion(attempt.workspaceId(), attempt.assessmentId(), attempt.policyVersion())
            .orElseThrow(this::snapshotUnavailable)
            .withWindow(attempt.windowOpensAt(), attempt.windowClosesAt());
    PublicationDetails publication =
        source
            .publicationDetails(attempt.workspaceId(), attempt.publicationId())
            .orElseThrow(this::snapshotUnavailable);
    FeedbackReleaseMode mode = policy.policy().feedbackReleaseMode();
    Instant releasedAt =
        mode == FeedbackReleaseMode.MANUAL_RELEASE
            ? releases
                .find(attempt.workspaceId(), attempt.assignmentId())
                .map(Release::releasedAt)
                .orElse(null)
            : null;
    FeedbackDetailLevel level = null;
    try {
      level =
          enforcement.feedback(
              policy,
              new FeedbackFacts(submittedAt, score == null ? null : score.gradedAt(), releasedAt));
    } catch (AssessmentPolicyException failure) {
      if (failure.error() != AssessmentPolicyError.FEEDBACK_NOT_AVAILABLE) throw failure;
    }
    ScoringStatus status = score == null ? null : score.status();
    if (level == null) {
      LockedReason reason =
          status == ScoringStatus.PENDING_MANUAL_REVIEW
              ? LockedReason.PENDING_MANUAL_REVIEW
              : LockedReason.NOT_RELEASED;
      return new StudentResult(
          attemptId,
          attempt.assignmentId(),
          publication.title(),
          publication.type(),
          attempt.attemptNumber(),
          submittedAt,
          status,
          new Feedback(false, mode, null, reason),
          null,
          null);
    }
    if (score == null || status != ScoringStatus.GRADED) throw snapshotUnavailable();
    List<StudentItem> items =
        level == FeedbackDetailLevel.SCORE_ONLY
            ? null
            : items(tenant, attempt, score, level == FeedbackDetailLevel.FULL_EXPLANATION);
    return new StudentResult(
        attemptId,
        attempt.assignmentId(),
        publication.title(),
        publication.type(),
        attempt.attemptNumber(),
        submittedAt,
        status,
        new Feedback(true, mode, level, null),
        new Score(score.autoScore(), score.maxScore()),
        items);
  }

  private List<StudentItem> items(
      TenantContext tenant, Attempt attempt, AttemptScore score, boolean includeKey) {
    Map<UUID, AttemptItem> pinned =
        attempts.items(attempt).stream()
            .collect(Collectors.toMap(AttemptItem::questionId, Function.identity()));
    return score.items().stream()
        .map(item -> item(tenant, attempt, pinned.get(item.questionId()), item, includeKey))
        .toList();
  }

  private StudentItem item(
      TenantContext tenant,
      Attempt attempt,
      AttemptItem pinned,
      ItemResult result,
      boolean includeKey) {
    if (pinned == null || pinned.questionVersion() != result.questionVersion())
      throw snapshotUnavailable();
    AttemptQuestionContent question =
        snapshots.reorder(
            pinned,
            snapshots.question(tenant, attempt, result.questionId(), result.questionVersion()));
    ResultAnswer correct =
        includeKey && result.type() != QuestionType.ESSAY
            ? ResultAnswer.from(
                keys.forSubmittedAttempt(
                        tenant, attempt, result.questionId(), result.questionVersion())
                    .correctAnswer())
            : null;
    return new StudentItem(
        result.position(),
        result.questionId(),
        result.type(),
        question.content(),
        question.answerItems().stream()
            .map(option -> new Option(option.itemKey(), option.content()))
            .toList(),
        ResultAnswer.from(result.rawAnswer()),
        result.outcome(),
        result.score(),
        result.maxScore(),
        correct);
  }

  private AttemptException snapshotUnavailable() {
    return new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE);
  }
}
