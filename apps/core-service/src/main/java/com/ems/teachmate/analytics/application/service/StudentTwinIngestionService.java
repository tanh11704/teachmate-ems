package com.ems.teachmate.analytics.application.service;

import com.ems.teachmate.analytics.application.port.in.StudentTwinIngestion;
import com.ems.teachmate.analytics.application.port.out.MaturityPolicySource;
import com.ems.teachmate.analytics.application.port.out.StudentTwinStore;
import com.ems.teachmate.analytics.domain.model.ConceptEvidence;
import com.ems.teachmate.analytics.domain.model.ConceptTwinState;
import com.ems.teachmate.analytics.domain.model.ConceptTwinState.Estimate;
import com.ems.teachmate.analytics.domain.model.EvidenceQuality;
import com.ems.teachmate.analytics.domain.model.EvidenceSource;
import com.ems.teachmate.analytics.domain.model.MaturityPolicy;
import com.ems.teachmate.analytics.domain.model.TwinScope;
import com.ems.teachmate.analytics.domain.service.MaturityClassifier;
import com.ems.teachmate.attempt.application.port.in.ScoredAttemptEvidence;
import com.ems.teachmate.attempt.application.port.in.ScoredAttemptEvidence.Concept;
import com.ems.teachmate.attempt.application.port.in.ScoredAttemptEvidence.Evidence;
import com.ems.teachmate.attempt.application.port.in.ScoredAttemptEvidence.Item;
import com.ems.teachmate.attempt.application.port.in.ScoredAttemptEvidence.ScoredRef;
import com.ems.teachmate.attempt.domain.model.ItemOutcome;
import com.ems.teachmate.attempt.domain.model.ScoringStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Slf4j
@RequiredArgsConstructor
class StudentTwinIngestionService implements StudentTwinIngestion {
  private final ScoredAttemptEvidence source;
  private final StudentTwinStore store;
  private final MaturityPolicySource policies;
  private final Clock clock;
  private final PlatformTransactionManager transactionManager;

  @Override
  @Transactional
  public void ingest(
      UUID eventId, UUID workspaceId, UUID attemptId, int scoreVersion, String correlationId) {
    ingestVersion(eventId, workspaceId, attemptId, scoreVersion, correlationId, false);
  }

  @Override
  public void reconcile(int batchSize) {
    if (batchSize <= 0)
      throw new IllegalArgumentException("Positive Student Twin batch size required");
    TransactionTemplate transaction = new TransactionTemplate(transactionManager);
    ScoredRef cursor = null;
    List<ScoredRef> batch;
    do {
      batch = source.scoredAfter(cursor, batchSize);
      for (ScoredRef ref : batch) {
        try {
          transaction.executeWithoutResult(
              status ->
                  ingestVersion(
                      null,
                      ref.workspaceId(),
                      ref.attemptId(),
                      ref.scoreVersion(),
                      "student-twin-reconciliation",
                      true));
        } catch (RuntimeException failure) {
          log.warn(
              "Student Twin reconciliation record failed workspaceId={} attemptId={} scoreVersion={} failureType={} correlationId=student-twin-reconciliation",
              ref.workspaceId(),
              ref.attemptId(),
              ref.scoreVersion(),
              failure.getClass().getSimpleName());
        }
        cursor = ref;
      }
    } while (batch.size() == batchSize);
  }

  private void ingestVersion(
      UUID eventId,
      UUID workspaceId,
      UUID attemptId,
      int scoreVersion,
      String correlationId,
      boolean refresh) {
    Optional<Evidence> loaded = source.load(workspaceId, attemptId, scoreVersion, correlationId);
    if (loaded.isEmpty()) {
      log.debug(
          "Student Twin source version unavailable workspaceId={} attemptId={} scoreVersion={} correlationId={}",
          workspaceId,
          attemptId,
          scoreVersion,
          correlationId);
      return;
    }
    Evidence attempt = loaded.get();
    TwinScope scope = new TwinScope(workspaceId, attempt.classroomId(), attempt.studentId());
    MaturityPolicy policy = policies.current();
    Map<UUID, Sample> samples = samples(attempt);
    if (samples.isEmpty()) return;

    store.lock(scope);
    boolean exists = store.hasEvidence(scope, attemptId, scoreVersion);
    if (exists && !refresh) return;
    Instant now = clock.instant();
    Set<UUID> inserted =
        exists
            ? Set.of()
            : store.insertEvidence(
                samples.values().stream()
                    .map(sample -> sample.evidence(scope, attempt, eventId, policy.version(), now))
                    .toList());
    Set<UUID> affected = refresh ? samples.keySet() : inserted;
    if (affected.isEmpty()) return;

    Map<UUID, ConceptTwinState> previous = store.latestStates(scope, affected);
    Map<UUID, List<ConceptEvidence>> rows =
        store.evidenceFor(scope, affected).stream()
            .collect(Collectors.groupingBy(ConceptEvidence::conceptId));
    rows.forEach(
        (conceptId, timeline) -> {
          Estimate estimate = MaturityClassifier.classify(timeline, policy, now);
          ConceptTwinState last = previous.get(conceptId);
          if (inserted.contains(conceptId)
              || last == null
              || !last.policyVersion().equals(policy.version())
              || !last.estimate().equals(estimate)) {
            store.appendState(
                scope,
                new ConceptTwinState(conceptId, policy.version(), estimate, now, now, attemptId));
          }
        });
  }

  private static Map<UUID, Sample> samples(Evidence attempt) {
    Map<UUID, Sample> result = new LinkedHashMap<>();
    for (Item item : attempt.items()) {
      for (Concept concept : item.concepts()) {
        result.computeIfAbsent(concept.conceptId(), ignored -> new Sample(concept)).items.add(item);
      }
    }
    return result;
  }

  private static final class Sample {
    private final Concept concept;
    private final List<Item> items = new ArrayList<>();

    private Sample(Concept concept) {
      this.concept = concept;
    }

    private ConceptEvidence evidence(
        TwinScope scope, Evidence attempt, UUID eventId, String policyVersion, Instant recordedAt) {
      int unanswered = 0;
      int pending = 0;
      BigDecimal earned = BigDecimal.ZERO;
      BigDecimal max = BigDecimal.ZERO;
      BigDecimal scoredMax = BigDecimal.ZERO;
      for (Item item : items) {
        if (!item.answered()) unanswered++;
        if (item.outcome() == ItemOutcome.PENDING_MANUAL_REVIEW) pending++;
        if (item.score() != null) {
          earned = earned.add(item.score());
          scoredMax = scoredMax.add(item.maxScore());
        }
        max = max.add(item.maxScore());
      }
      EvidenceQuality quality =
          attempt.status() == ScoringStatus.GRADED && pending == 0
              ? EvidenceQuality.VALID
              : EvidenceQuality.PENDING_MANUAL_REVIEW;
      return new ConceptEvidence(
          scope,
          concept.conceptId(),
          concept.name(),
          concept.subjectName(),
          attempt.attemptId(),
          attempt.scoreVersion(),
          attempt.assignmentId(),
          attempt.assessmentId(),
          attempt.publicationId(),
          EvidenceSource.valueOf(attempt.type().name()),
          attempt.assignmentKind(),
          items.size(),
          items.size() - unanswered,
          unanswered,
          pending,
          earned,
          scoredMax.signum() > 0 ? scoredMax : max,
          quality,
          attempt.submittedAt(),
          recordedAt,
          eventId,
          policyVersion);
    }
  }
}
