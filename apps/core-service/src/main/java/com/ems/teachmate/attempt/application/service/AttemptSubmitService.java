package com.ems.teachmate.attempt.application.service;

import com.ems.teachmate.assessment.application.port.in.AttemptPolicyEnforcement;
import com.ems.teachmate.assessment.application.port.in.AttemptStartSource;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.assessment.domain.model.PolicySnapshot;
import com.ems.teachmate.attempt.application.port.in.ScoreAttempt;
import com.ems.teachmate.attempt.application.port.in.SubmitAttempt;
import com.ems.teachmate.attempt.application.port.out.AttemptAnswerStore;
import com.ems.teachmate.attempt.application.port.out.AttemptStore;
import com.ems.teachmate.attempt.application.port.out.AttemptSubmissionStore;
import com.ems.teachmate.attempt.application.port.out.AttemptSubmissionStore.Submission;
import com.ems.teachmate.attempt.application.port.out.ProcessingConsent;
import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import com.ems.teachmate.attempt.domain.model.Attempt;
import com.ems.teachmate.attempt.domain.model.AttemptAnswer;
import com.ems.teachmate.attempt.domain.model.AttemptStatus;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.DomainEventPublisher;
import com.ems.teachmate.platform.application.service.IdempotencyException;
import com.ems.teachmate.platform.application.service.RequestHash;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AttemptSubmitService implements SubmitAttempt {
  private final OwnedAttemptLoader owned;
  private final AttemptStore attempts;
  private final AttemptAnswerStore answers;
  private final AttemptSubmissionStore submissions;
  private final AttemptStartSource source;
  private final AttemptPolicyEnforcement enforcement;
  private final DomainEventPublisher events;
  private final ScoreAttempt scoring;
  private final ProcessingConsent processingConsent;

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Receipt submit(
      TenantContext tenant,
      UUID attemptId,
      UUID key,
      Map<UUID, Integer> answerVersions,
      Instant receivedAt) {
    Attempt attempt = owned.load(tenant, attemptId, receivedAt);
    attempts.lockPublication(attempt.workspaceId(), attempt.publicationId(), false);
    // Serialize submissions and autosaves on the same row, including replays after commit.
    AttemptStatus status =
        attempts
            .lockStatus(attempt)
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_NOT_FOUND));
    String payloadHash = RequestHash.sha256(new TreeMap<>(answerVersions).toString());
    if (status == AttemptStatus.SUBMITTED) {
      Submission previous =
          submissions
              .find(attempt)
              .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE));
      if (!previous.key().equals(key)) {
        throw new AttemptException(AttemptError.ATTEMPT_NOT_IN_PROGRESS);
      }
      if (!previous.payloadHash().equals(payloadHash)) throw new IdempotencyException(true);
      return previous.receipt();
    }
    processingConsent.requireAllowed(tenant.accountId());
    requireOnTime(attempt, receivedAt);
    Map<UUID, Integer> savedVersions =
        answers.findAll(attempt).stream()
            .collect(Collectors.toMap(AttemptAnswer::questionId, AttemptAnswer::version));
    if (!savedVersions.equals(answerVersions)) {
      throw new AttemptException(AttemptError.SUBMISSION_ANSWERS_CHANGED);
    }

    // Existing rows, including tombstones, become the final snapshot when the status changes.
    Instant submittedAt = receivedAt.truncatedTo(ChronoUnit.MICROS);
    Receipt receipt = new Receipt(attemptId, submittedAt, tenant.correlationId());
    // A start request may have marked this attempt expired while this on-time submission waited.
    if (!attempts.markSubmitted(attempt)) {
      throw new AttemptException(AttemptError.ATTEMPT_NOT_IN_PROGRESS);
    }
    submissions.insert(attempt, new Submission(key, payloadHash, receipt));
    scoring.score(tenant, attempt, submittedAt);
    events.publish(
        new DomainEventEnvelope(
            UUID.randomUUID(),
            "attempt.submitted",
            1,
            attempt.workspaceId(),
            attemptId,
            submittedAt,
            submittedAt,
            receipt.correlationId(),
            null,
            "core-service",
            Map.of(
                "attemptId",
                attemptId.toString(),
                "idempotencyKey",
                key.toString(),
                "submittedAt",
                submittedAt.toString())));
    return receipt;
  }

  private void requireOnTime(Attempt attempt, Instant receivedAt) {
    PolicySnapshot snapshot =
        source
            .policyVersion(attempt.workspaceId(), attempt.assessmentId(), attempt.policyVersion())
            .orElseThrow(() -> new AttemptException(AttemptError.ATTEMPT_SNAPSHOT_UNAVAILABLE));
    try {
      enforcement.submit(
          snapshot.withWindow(attempt.windowOpensAt(), attempt.windowClosesAt()),
          attempt.startedAt(),
          receivedAt);
    } catch (AssessmentPolicyException rejected) {
      throw new AttemptException(AttemptError.ATTEMPT_DEADLINE_PASSED, rejected);
    }
  }
}
