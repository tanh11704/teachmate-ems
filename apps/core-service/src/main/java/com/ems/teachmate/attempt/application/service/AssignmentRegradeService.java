package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.AssignmentResultsAccess;
import com.ems.teachmate.assessment.application.port.in.AssignmentResultsAccess.ResultScope;
import com.ems.teachmate.assessment.application.port.in.RecordQuestionOutcomes;
import com.ems.teachmate.assessment.domain.model.QuestionExposureStats.ExposureOutcome;
import com.ems.teachmate.attempt.application.port.in.AssignmentRegrades;
import com.ems.teachmate.attempt.application.port.in.AssignmentResults.Student;
import com.ems.teachmate.attempt.application.port.out.AttemptGradingKeys;
import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.application.port.out.AttemptSubmissionStore;
import com.ems.teachmate.attempt.application.port.out.QuestionCorrections;
import com.ems.teachmate.attempt.application.port.out.QuestionFeedbackStore;
import com.ems.teachmate.attempt.application.port.out.RegradeStore;
import com.ems.teachmate.attempt.application.query.ResultAnswer;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptItem;
import com.ems.teachmate.attempt.domain.model.AttemptScore;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.attempt.domain.model.GradingKey;
import com.ems.teachmate.attempt.domain.model.ItemResult;
import com.ems.teachmate.attempt.domain.model.Regrade;
import com.ems.teachmate.attempt.domain.model.Regrade.Change;
import com.ems.teachmate.attempt.domain.service.Regrader;
import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.notification.application.port.in.ResultNotices;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class AssignmentRegradeService implements AssignmentRegrades {
  private final AssignmentResultsAccess access;
  private final AttemptStore attempts;
  private final AttemptScoreStore scores;
  private final AttemptSubmissionStore submissions;
  private final AttemptGradingKeys keys;
  private final QuestionCorrections corrections;
  private final RegradeStore regrades;
  private final QuestionFeedbackStore feedback;
  private final AccountLookupUseCase accounts;
  private final AttemptFeedbackGate feedbackGate;
  private final RecordQuestionOutcomes exposures;
  private final ResultNotices notices;
  private final DomainEventPublisher events;
  private final AuditTrailRecorder audit;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Preview preview(
      TenantContext tenant,
      UUID assessmentId,
      UUID assignmentId,
      UUID questionId,
      int correctedVersion) {
    ResultScope scope = access.requireRelease(tenant, assessmentId, assignmentId);
    GradingKey corrected =
        corrections.correctionCandidate(
            tenant, scope.publicationId(), questionId, correctedVersion);
    GradingKey pinned = keys.pinnedForReviewer(tenant, scope.publicationId(), questionId);
    List<Evaluation> evaluations = evaluate(scope, questionId, corrected, now(), false);
    Map<UUID, String> names =
        accounts.accountDisplayNames(
            evaluations.stream().map(row -> row.attempt().studentId()).distinct().toList());
    List<PreviewRow> rows =
        evaluations.stream()
            .map(
                row ->
                    new PreviewRow(
                        row.attempt().id(),
                        new Student(
                            row.attempt().studentId(), names.get(row.attempt().studentId())),
                        row.previous().autoScore(),
                        row.revised().autoScore(),
                        row.previous().status(),
                        row.revised().status(),
                        row.changed()))
            .toList();
    int changed = changedCount(evaluations);
    return new Preview(
        questionId,
        pinned.version(),
        corrected.version(),
        ResultAnswer.from(pinned.correctAnswer()),
        ResultAnswer.from(corrected.correctAnswer()),
        rows.size(),
        changed,
        rows.size() - changed,
        rows);
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Action regrade(
      TenantContext tenant,
      UUID assessmentId,
      UUID assignmentId,
      UUID questionId,
      int correctedVersion,
      String reason) {
    ResultScope scope = access.requireRelease(tenant, assessmentId, assignmentId);
    String cleanReason = reason == null ? "" : reason.strip();
    if (cleanReason.isEmpty()
        || cleanReason.indexOf(0) >= 0
        || cleanReason.codePointCount(0, cleanReason.length()) > 500)
      throw new AttemptException(AttemptError.REGRADE_INVALID, "/reason");

    GradingKey corrected =
        corrections.correctionCandidate(
            tenant, scope.publicationId(), questionId, correctedVersion);
    UUID workspaceId = scope.workspaceId();
    // Submit takes the shared lock before locking an attempt. New attempts cannot submit with
    // an old key while the regrade is collecting or updating this assignment's attempts.
    attempts.lockPublication(workspaceId, scope.publicationId(), true);
    Optional<Regrade> previous =
        regrades.find(workspaceId, assignmentId, questionId, correctedVersion);
    if (previous.isPresent()) return new Action(receipt(previous.get()), false);

    Instant now = now();
    GradingKey pinned = keys.pinnedForReviewer(tenant, scope.publicationId(), questionId);
    List<Evaluation> evaluations = evaluate(scope, questionId, corrected, now, true);
    Regrade regrade =
        new Regrade(
            UUID.randomUUID(),
            assignmentId,
            scope.publicationId(),
            questionId,
            pinned.version(),
            correctedVersion,
            cleanReason,
            tenant.accountId(),
            now,
            tenant.correlationId(),
            evaluations.size(),
            changedCount(evaluations));
    if (!regrades.insert(workspaceId, regrade)) {
      Regrade existing =
          regrades
              .find(workspaceId, assignmentId, questionId, correctedVersion)
              .orElseThrow(AssignmentRegradeService::snapshotUnavailable);
      return new Action(receipt(existing), false);
    }

    corrections.recordCorrection(
        tenant, scope.publicationId(), questionId, correctedVersion, cleanReason);
    for (Evaluation evaluation : evaluations) {
      if (evaluation.changed()) apply(tenant, regrade, evaluation);
    }
    feedback.resolve(workspaceId, regrade);
    audit.record(
        new RecordAuditCommand(
            AuditSource.ACCESS_CONTROL,
            "ATTEMPT_REGRADED",
            tenant.accountId(),
            workspaceId,
            "ASSESSMENT_ASSIGNMENT",
            assignmentId.toString(),
            null,
            null,
            Map.of(
                "regradeId",
                regrade.id().toString(),
                "questionId",
                questionId.toString(),
                "fromVersion",
                pinned.version(),
                "toVersion",
                correctedVersion,
                "reason",
                cleanReason,
                "changedCount",
                regrade.changedCount()),
            now));
    return new Action(receipt(regrade), true);
  }

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public History history(TenantContext tenant, UUID assessmentId, UUID assignmentId) {
    UUID workspaceId = access.requireRead(tenant, assessmentId, assignmentId).workspaceId();
    List<Regrade> records = regrades.forAssignment(workspaceId, assignmentId);
    Map<UUID, String> names =
        accounts.accountDisplayNames(records.stream().map(Regrade::actorId).distinct().toList());
    Map<UUID, List<Change>> changes =
        regrades.changesForAssignment(workspaceId, assignmentId).stream()
            .collect(Collectors.groupingBy(Change::regradeId));
    return new History(
        records.stream()
            .map(
                row ->
                    new HistoryEntry(
                        receipt(row),
                        names.get(row.actorId()),
                        changes.getOrDefault(row.id(), List.of())))
            .toList());
  }

  private List<Evaluation> evaluate(
      ResultScope scope, UUID questionId, GradingKey corrected, Instant now, boolean lock) {
    List<Evaluation> result = new ArrayList<>();
    for (Attempt attempt :
        attempts.forAssignment(scope.workspaceId(), scope.assignmentId(), lock)) {
      if (attempt.status() != AttemptStatus.SUBMITTED
          || !scope.publicationId().equals(attempt.publicationId())) continue;
      Optional<AttemptScore> latest = scores.latest(scope.workspaceId(), attempt.id());
      if (latest.isEmpty()) continue;
      AttemptScore score = latest.get();
      score.items().stream()
          .filter(item -> item.questionId().equals(questionId))
          .findFirst()
          .ifPresent(old -> result.add(evaluateItem(attempt, score, old, corrected, now)));
    }
    return result;
  }

  private Evaluation evaluateItem(
      Attempt attempt, AttemptScore score, ItemResult old, GradingKey corrected, Instant now) {
    if (old.keyVersion() >= corrected.version()) return new Evaluation(attempt, score, score, old);
    AttemptItem pinned =
        attempts.items(attempt).stream()
            .filter(item -> item.questionId().equals(old.questionId()))
            .findFirst()
            .orElseThrow(AssignmentRegradeService::snapshotUnavailable);
    ItemResult revised = Regrader.regrade(old, pinned, corrected);
    if (revised.outcome() == old.outcome() && samePoints(old.score(), revised.score()))
      return new Evaluation(attempt, score, score, old);
    List<ItemResult> items =
        score.items().stream()
            .map(item -> item.questionId().equals(old.questionId()) ? revised : item)
            .toList();
    return new Evaluation(attempt, score, AttemptScore.regraded(score, items, now), revised);
  }

  private void apply(TenantContext tenant, Regrade regrade, Evaluation evaluation) {
    Attempt attempt = evaluation.attempt();
    AttemptScore previous = evaluation.previous();
    AttemptScore revised = evaluation.revised();
    scores.insertNextVersion(attempt, revised);
    Change change =
        new Change(
            regrade.id(),
            attempt.id(),
            attempt.studentId(),
            previous.scoreVersion(),
            revised.scoreVersion(),
            previous.autoScore(),
            revised.autoScore(),
            previous.status(),
            revised.status());
    regrades.insertChange(attempt.workspaceId(), change);

    Instant submittedAt =
        submissions
            .find(attempt)
            .orElseThrow(AssignmentRegradeService::snapshotUnavailable)
            .receipt()
            .submittedAt();
    ExposureOutcome outcome =
        switch (evaluation.item().outcome()) {
          case CORRECT -> ExposureOutcome.CORRECT;
          case PARTIALLY_CORRECT, INCORRECT, UNANSWERED -> ExposureOutcome.INCORRECT;
          case PENDING_MANUAL_REVIEW -> null;
        };
    TenantContext student =
        new TenantContext(attempt.workspaceId(), attempt.studentId(), tenant.correlationId());
    exposures.revise(
        student, attempt.id(), regrade.questionId(), submittedAt, outcome, regrade.createdAt());
    publish(tenant, regrade, change);
    if (!samePoints(previous.autoScore(), revised.autoScore())
        && feedbackGate.availableLevel(attempt, feedbackGate.policy(attempt), submittedAt, previous)
            != null) {
      UUID dedupeId =
          UUID.nameUUIDFromBytes(
              (regrade.id() + ":" + attempt.id()).getBytes(StandardCharsets.UTF_8));
      notices.scoreRevised(
          attempt.workspaceId(), attempt.studentId(), attempt.assignmentId(), dedupeId);
    }
  }

  private void publish(TenantContext tenant, Regrade regrade, Change change) {
    Instant now = regrade.createdAt();
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "attempt.regraded",
            1,
            tenant.tenantId(),
            change.attemptId(),
            now,
            now,
            tenant.correlationId(),
            null,
            "core-service",
            Map.ofEntries(
                Map.entry("attemptId", change.attemptId().toString()),
                Map.entry("oldScore", change.oldScore()),
                Map.entry("newScore", change.newScore()),
                Map.entry("reason", regrade.reason()),
                Map.entry("actorId", regrade.actorId().toString()),
                Map.entry("regradeId", regrade.id().toString()),
                Map.entry("questionId", regrade.questionId().toString()),
                Map.entry("assignmentId", regrade.assignmentId().toString()),
                Map.entry("previousScoreVersion", change.previousScoreVersion()),
                Map.entry("scoreVersion", change.scoreVersion()),
                Map.entry("status", change.newStatus().name()))));
  }

  private static boolean samePoints(BigDecimal old, BigDecimal updated) {
    return old == null || updated == null
        ? Objects.equals(old, updated)
        : old.compareTo(updated) == 0;
  }

  private static int changedCount(List<Evaluation> evaluations) {
    return (int) evaluations.stream().filter(Evaluation::changed).count();
  }

  private static Receipt receipt(Regrade row) {
    return new Receipt(
        row.id(),
        row.assignmentId(),
        row.publicationId(),
        row.questionId(),
        row.fromVersion(),
        row.toVersion(),
        row.reason(),
        row.actorId(),
        row.createdAt(),
        row.affectedCount(),
        row.changedCount(),
        row.affectedCount() - row.changedCount());
  }

  private static AttemptException snapshotUnavailable() {
    return new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE);
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }

  private record Evaluation(
      Attempt attempt, AttemptScore previous, AttemptScore revised, ItemResult item) {
    boolean changed() {
      return previous.scoreVersion() != revised.scoreVersion();
    }
  }
}
