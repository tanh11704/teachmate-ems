package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignmentResultsAccess;
import com.ems.teachmate.assessment.application.port.in.AssignmentResultsAccess.ResultScope;
import com.ems.teachmate.assessment.domain.model.AssessmentPolicy.FeedbackReleaseMode;
import com.ems.teachmate.attempt.application.port.in.AssignmentResults;
import com.ems.teachmate.attempt.application.port.out.AttemptGradingKeys;
import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore;
import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore.SubmittedAttemptRow;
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
import com.ems.teachmate.attempt.domain.model.GradingKey;
import com.ems.teachmate.attempt.domain.model.ItemResult;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class AssignmentResultService implements AssignmentResults {
  private final AssignmentResultsAccess access;
  private final AttemptStore attempts;
  private final AttemptScoreStore scores;
  private final AttemptSubmissionStore submissions;
  private final AttemptGradingKeys keys;
  private final FeedbackReleaseStore releases;
  private final AccountLookupUseCase accounts;
  private final AuditTrailRecorder audit;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true)
  public Listing list(TenantContext tenant, UUID assessmentId, UUID assignmentId) {
    ResultScope scope = access.requireRead(tenant, assessmentId, assignmentId);
    FeedbackRelease notice =
        notice(
            scope.policySnapshot().policy().feedbackReleaseMode(),
            releases.find(scope.workspaceId(), assignmentId).orElse(null));
    List<SubmittedAttemptRow> rows =
        scores.submittedForAssignment(scope.workspaceId(), assignmentId);
    Map<UUID, String> names =
        accounts.accountDisplayNames(
            rows.stream().map(SubmittedAttemptRow::studentId).distinct().toList());
    return new Listing(
        notice,
        rows.stream()
            .map(
                row ->
                    new Summary(
                        row.attemptId(),
                        new Student(row.studentId(), names.get(row.studentId())),
                        row.attemptNumber(),
                        row.submittedAt(),
                        row.scoringStatus(),
                        row.autoScore(),
                        row.maxScore(),
                        row.scoringStatus() == ScoringStatus.GRADED ? row.autoScore() : null))
            .toList());
  }

  @Override
  @Transactional(readOnly = true)
  public Detail detail(TenantContext tenant, UUID assessmentId, UUID assignmentId, UUID attemptId) {
    ResultScope scope = access.requireRead(tenant, assessmentId, assignmentId);
    Attempt attempt =
        attempts
            .findSubmitted(scope.workspaceId(), assignmentId, attemptId)
            .filter(
                a ->
                    a.publicationId().equals(scope.publicationId())
                        && a.assessmentId().equals(assessmentId))
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_NOT_FOUND));
    Instant submittedAt =
        submissions
            .find(attempt)
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE))
            .receipt()
            .submittedAt();
    Student student =
        new Student(
            attempt.studentId(),
            accounts.accountDisplayNames(List.of(attempt.studentId())).get(attempt.studentId()));
    AttemptScore score = scores.latest(scope.workspaceId(), attemptId).orElse(null);
    if (score == null)
      return new Detail(
          attemptId,
          assignmentId,
          student,
          attempt.attemptNumber(),
          submittedAt,
          null,
          null,
          null,
          null,
          null,
          null,
          List.of());
    Map<UUID, Integer> pinnedVersions =
        attempts.items(attempt).stream()
            .collect(Collectors.toMap(AttemptItem::questionId, AttemptItem::questionVersion));
    return new Detail(
        attemptId,
        assignmentId,
        student,
        attempt.attemptNumber(),
        submittedAt,
        score.status(),
        score.scoreVersion(),
        score.ruleset(),
        score.autoScore(),
        score.maxScore(),
        score.status() == ScoringStatus.GRADED ? score.autoScore() : null,
        score.items().stream()
            .map(
                item -> {
                  if (pinnedVersions.getOrDefault(item.questionId(), 0) != item.questionVersion())
                    throw new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE);
                  return item(tenant, scope.publicationId(), score.scoreVersion(), item);
                })
            .toList());
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ReleaseAction release(TenantContext tenant, UUID assessmentId, UUID assignmentId) {
    ResultScope scope = access.requireRelease(tenant, assessmentId, assignmentId);
    FeedbackReleaseMode mode = scope.policySnapshot().policy().feedbackReleaseMode();
    if (mode != FeedbackReleaseMode.MANUAL_RELEASE)
      throw new AttemptException(AttemptError.FEEDBACK_RELEASE_NOT_MANUAL);
    Release release =
        new Release(
            clock.instant().truncatedTo(ChronoUnit.MICROS),
            tenant.accountId(),
            tenant.correlationId());
    if (!releases.insertIfAbsent(scope.workspaceId(), assignmentId, release)) {
      Release previous =
          releases
              .find(scope.workspaceId(), assignmentId)
              .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE));
      return new ReleaseAction(notice(mode, previous), false);
    }
    audit.record(
        new RecordAuditCommand(
            AuditSource.ACCESS_CONTROL,
            "ATTEMPT_FEEDBACK_RELEASED",
            tenant.accountId(),
            scope.workspaceId(),
            "ASSESSMENT_ASSIGNMENT",
            assignmentId.toString(),
            null,
            null,
            Map.of("releasedAt", release.releasedAt().toString()),
            release.releasedAt()));
    return new ReleaseAction(notice(mode, release), true);
  }

  private GraderItem item(
      TenantContext tenant, UUID publicationId, int scoreVersion, ItemResult item) {
    GradingKey key = keys.forReviewer(tenant, publicationId, item.questionId(), item.keyVersion());
    return new GraderItem(
        item.position(),
        item.questionId(),
        item.questionVersion(),
        item.type(),
        ResultAnswer.from(item.rawAnswer()),
        item.normalizedAnswer(),
        item.outcome(),
        item.score(),
        item.maxScore(),
        ResultAnswer.from(key.correctAnswer()),
        key.gradingGuide(),
        scoreVersion,
        item.keyVersion());
  }

  private FeedbackRelease notice(FeedbackReleaseMode mode, Release release) {
    return release == null
        ? new FeedbackRelease(mode, null, null)
        : new FeedbackRelease(mode, release.releasedAt(), release.releasedBy());
  }
}
