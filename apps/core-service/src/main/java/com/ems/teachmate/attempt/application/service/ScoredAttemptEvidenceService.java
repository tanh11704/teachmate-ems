package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.AttemptStartSource;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource.AssignmentEvidenceContext;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource.PublicationDetails;
import com.ems.teachmate.attempt.application.port.in.ScoredAttemptEvidence;
import com.ems.teachmate.attempt.application.port.out.AttemptItemConcepts;
import com.ems.teachmate.attempt.application.port.out.AttemptScoreStore;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.application.port.out.AttemptSubmissionStore;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptScore;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class ScoredAttemptEvidenceService implements ScoredAttemptEvidence {
  private final AttemptStore attempts;
  private final AttemptScoreStore scores;
  private final AttemptSubmissionStore submissions;
  private final AttemptStartSource assignments;
  private final AttemptItemConcepts concepts;

  @Override
  public Optional<Evidence> load(
      UUID workspaceId, UUID attemptId, int scoreVersion, String correlationId) {
    Optional<AttemptScore> score =
        scores.latest(workspaceId, attemptId).filter(s -> s.scoreVersion() == scoreVersion);
    return score.flatMap(
        s ->
            attempts
                .findSubmitted(workspaceId, attemptId)
                .map(attempt -> snapshot(attempt, s, correlationId)));
  }

  private Evidence snapshot(Attempt attempt, AttemptScore score, String correlationId) {
    AssignmentEvidenceContext assignment =
        assignments
            .assignmentEvidenceContext(attempt.workspaceId(), attempt.assignmentId())
            .orElseThrow(ScoredAttemptEvidenceService::unavailable);
    PublicationDetails publication =
        assignments
            .publicationDetails(attempt.workspaceId(), attempt.publicationId())
            .orElseThrow(ScoredAttemptEvidenceService::unavailable);
    Instant submitted =
        submissions
            .find(attempt)
            .orElseThrow(ScoredAttemptEvidenceService::unavailable)
            .receipt()
            .submittedAt();
    Map<UUID, List<Concept>> labels =
        concepts.forSubmittedAttempt(attempt, score.items(), correlationId);
    List<Item> items =
        score.items().stream()
            .map(
                item ->
                    new Item(
                        item.questionId(),
                        item.questionVersion(),
                        item.outcome(),
                        item.rawAnswer() != null,
                        item.score(),
                        item.maxScore(),
                        labels.getOrDefault(item.questionId(), List.of())))
            .toList();
    return new Evidence(
        attempt.workspaceId(),
        attempt.id(),
        attempt.studentId(),
        attempt.assignmentId(),
        attempt.assessmentId(),
        attempt.publicationId(),
        assignment.classroomId(),
        assignment.kind(),
        publication.type(),
        score.scoreVersion(),
        score.status(),
        submitted,
        score.scoredAt(),
        items);
  }

  @Override
  public List<ScoredRef> scoredAfter(ScoredRef after, int limit) {
    AttemptScoreStore.ScoredRef cursor =
        after == null
            ? null
            : new AttemptScoreStore.ScoredRef(
                after.workspaceId(), after.attemptId(), after.scoreVersion(), after.scoredAt());
    return scores.scoredAfter(cursor, limit).stream()
        .map(
            ref ->
                new ScoredRef(
                    ref.workspaceId(), ref.attemptId(), ref.scoreVersion(), ref.scoredAt()))
        .toList();
  }

  private static AttemptException unavailable() {
    return new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE);
  }
}
