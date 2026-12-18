package com.ems.teachmate.telemetry.application.service;

import static com.ems.teachmate.telemetry.domain.model.RejectionCode.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.attempt.application.port.in.AttemptTelemetryAccess.TelemetryAttempt;
import com.ems.teachmate.attempt.application.port.in.QuestionUsageRecorder;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.ExternalDomainEventPublisher;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import com.ems.teachmate.telemetry.application.port.in.IngestTelemetryBatch.RawEvent;
import com.ems.teachmate.telemetry.application.port.in.IngestTelemetryBatch.Receipt;
import com.ems.teachmate.telemetry.application.port.in.IngestTelemetryBatch.Rejection;
import com.ems.teachmate.telemetry.application.port.out.TelemetryAttempts;
import com.ems.teachmate.telemetry.application.port.out.TelemetryConsent;
import com.ems.teachmate.telemetry.application.port.out.TelemetryReceiptStore;
import com.ems.teachmate.telemetry.application.port.out.TelemetryReceiptStore.Identity;
import com.ems.teachmate.telemetry.domain.model.TelemetryEventType;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

class TelemetryIngestServiceTests {
  private static final Instant START = Instant.parse("2026-12-13T09:00:00Z");
  private static final Instant DEADLINE = START.plusSeconds(600);
  private static final Instant RECEIVED = START.plusSeconds(60);
  private final UUID workspace = UUID.randomUUID();
  private final UUID student = UUID.randomUUID();
  private final UUID attempt = UUID.randomUUID();
  private final UUID question = UUID.randomUUID();
  private final TenantContext tenant = new TenantContext(UUID.randomUUID(), student, "tm70");
  private final TelemetryAttempts attempts = mock(TelemetryAttempts.class);
  private final TelemetryConsent consent = mock(TelemetryConsent.class);
  private final TelemetryReceiptStore receipts = mock(TelemetryReceiptStore.class);
  private final ExternalDomainEventPublisher publisher = mock(ExternalDomainEventPublisher.class);
  private final QuestionUsageRecorder usage = mock(QuestionUsageRecorder.class);
  private final TelemetryIngestService service =
      new TelemetryIngestService(
          attempts,
          consent,
          receipts,
          publisher,
          usage,
          TransactionOperations.withoutTransaction(),
          Duration.ofMinutes(5));

  @BeforeEach
  void snapshot() {
    when(attempts.findOwned(tenant, attempt))
        .thenReturn(
            Optional.of(
                new TelemetryAttempt(
                    attempt,
                    workspace,
                    student,
                    START,
                    DEADLINE,
                    Map.of(question, 7),
                    Map.of(question, Set.of("A")))));
  }

  @Test
  void deduplicatesInBatchAndPublishesOneOpenedUsingTheSnapshot() {
    allowAndClaim();
    UUID id = UUID.randomUUID();
    RawEvent event = opened(id, attempt, question, START);
    Receipt result =
        service.ingest(
            tenant, List.of(event, event, skipped(id, attempt, question, START)), RECEIVED);
    assertThat(result)
        .isEqualTo(new Receipt(2, 1, 1, List.of(new Rejection(2, id, EVENT_ID_CONFLICT))));
    verify(attempts).findOwned(tenant, attempt);
    verify(usage).recordOpened(workspace, attempt, new QuestionVersionRef(question, 7), id, START);
    ArgumentCaptor<DomainEventEnvelope> captured =
        ArgumentCaptor.forClass(DomainEventEnvelope.class);
    verify(publisher).publishIfAbsent(captured.capture());
    DomainEventEnvelope envelope = captured.getValue();
    assertThat(envelope.eventId()).isEqualTo(id);
    assertThat(envelope.tenantId()).isEqualTo(workspace);
    assertThat(envelope.aggregateId()).isEqualTo(attempt);
    assertThat(envelope.receivedAt()).isEqualTo(RECEIVED);
    assertThat(envelope.payload()).doesNotContainKeys("tenantId", "studentId", "email");
  }

  @Test
  void classifiesStoredReceiptsAndHidesReceiptsOfOtherAccounts() {
    UUID replay = UUID.randomUUID();
    UUID conflict = UUID.randomUUID();
    UUID foreign = UUID.randomUUID();
    when(consent.allowed(student)).thenReturn(true);
    when(receipts.claim(eq(student), anyList(), eq(RECEIVED), eq("tm70"))).thenReturn(Set.of());
    when(receipts.find(Set.of(workspace), student, Set.of(replay, conflict, foreign)))
        .thenReturn(
            Map.of(
                replay,
                new Identity(workspace, attempt, TelemetryEventType.QUESTION_OPENED),
                conflict,
                new Identity(workspace, attempt, TelemetryEventType.QUESTION_FLAGGED)));
    Receipt result =
        service.ingest(
            tenant,
            List.of(
                opened(replay, attempt, question, START),
                opened(conflict, attempt, question, START),
                opened(foreign, attempt, question, START)),
            RECEIVED);
    assertThat(result)
        .isEqualTo(
            new Receipt(
                1,
                1,
                2,
                List.of(
                    new Rejection(1, conflict, EVENT_ID_CONFLICT),
                    new Rejection(2, foreign, EVENT_ID_CONFLICT))));
    verifyNoInteractions(publisher, usage);
  }

  @Test
  void reportsAClientIdCollisionWithAnExistingOutboxEvent() {
    allowAndClaim();
    UUID id = UUID.randomUUID();
    when(publisher.publishIfAbsent(any())).thenReturn(false);
    Receipt result =
        service.ingest(tenant, List.of(opened(id, attempt, question, START)), RECEIVED);
    assertThat(result)
        .isEqualTo(new Receipt(0, 0, 1, List.of(new Rejection(0, id, EVENT_ID_CONFLICT))));
    verify(receipts).release(workspace, student, id);
    verifyNoInteractions(usage);
  }

  @Test
  void rejectsMissingAttemptsQuestionsAndMalformedItemsIndividually() {
    UUID missingAttempt = UUID.randomUUID();
    UUID missingQuestion = UUID.randomUUID();
    Receipt result =
        service.ingest(
            tenant,
            List.of(
                opened(missingAttempt, UUID.randomUUID(), question, START),
                opened(missingQuestion, attempt, UUID.randomUUID(), START),
                new RawEvent(null)),
            RECEIVED);
    assertThat(result.rejections())
        .containsExactly(
            new Rejection(0, missingAttempt, ATTEMPT_NOT_FOUND),
            new Rejection(1, missingQuestion, QUESTION_NOT_IN_ATTEMPT),
            new Rejection(2, null, INVALID_EVENT));
    verifyNoInteractions(consent, receipts, publisher, usage);
  }

  @Test
  void enforcesInclusiveSkewBoundariesForTheEarlierOfReceiveTimeAndDeadline() {
    assertWindow(RECEIVED, RECEIVED.plusSeconds(300));
    assertWindow(DEADLINE.plusSeconds(900), DEADLINE.plusSeconds(300));
  }

  @Test
  void deniedConsentDropsAllOtherwiseValidEventsIncludingOpenedAndDuplicates() {
    UUID id = UUID.randomUUID();
    RawEvent event = opened(id, attempt, question, START);
    Receipt result = service.ingest(tenant, List.of(event, event), RECEIVED);
    assertThat(result)
        .isEqualTo(
            new Receipt(
                0,
                0,
                2,
                List.of(
                    new Rejection(0, id, ANALYTICS_NOT_PERMITTED),
                    new Rejection(1, id, ANALYTICS_NOT_PERMITTED))));
    verify(consent).allowed(student);
    verifyNoInteractions(receipts, publisher);
    verify(usage, never()).recordOpened(any(), any(), any(), any(), any());
  }

  private void assertWindow(Instant receivedAt, Instant upper) {
    allowAndClaim();
    UUID before = UUID.randomUUID();
    UUID after = UUID.randomUUID();
    Receipt result =
        service.ingest(
            tenant,
            List.of(
                skipped(UUID.randomUUID(), attempt, question, START.minusSeconds(300)),
                skipped(before, attempt, question, START.minusSeconds(301)),
                skipped(UUID.randomUUID(), attempt, question, upper),
                skipped(after, attempt, question, upper.plusSeconds(1))),
            receivedAt);
    assertThat(result)
        .isEqualTo(
            new Receipt(
                2,
                0,
                2,
                List.of(
                    new Rejection(1, before, OCCURRED_AT_OUT_OF_RANGE),
                    new Rejection(3, after, OCCURRED_AT_OUT_OF_RANGE))));
  }

  private void allowAndClaim() {
    when(consent.allowed(student)).thenReturn(true);
    when(publisher.publishIfAbsent(any())).thenReturn(true);
    when(receipts.claim(eq(student), anyList(), any(), eq("tm70")))
        .thenAnswer(
            call -> {
              List<TelemetryReceiptStore.Receipt> rows = call.getArgument(1);
              return rows.stream()
                  .map(TelemetryReceiptStore.Receipt::eventId)
                  .collect(Collectors.toSet());
            });
  }

  private RawEvent opened(UUID id, UUID attemptId, UUID questionId, Instant time) {
    return event(
        id,
        attemptId,
        questionId,
        time,
        "question.opened",
        Map.of(
            "attemptId",
            attemptId.toString(),
            "questionId",
            questionId.toString(),
            "index",
            1,
            "timestamp",
            time.toString()));
  }

  private RawEvent skipped(UUID id, UUID attemptId, UUID questionId, Instant time) {
    return event(
        id,
        attemptId,
        questionId,
        time,
        "question.skipped",
        Map.of("questionId", questionId.toString(), "elapsed", 0));
  }

  private RawEvent event(
      UUID id,
      UUID attemptId,
      UUID questionId,
      Instant time,
      String type,
      Map<String, Object> payload) {
    return new RawEvent(
        Map.of(
            "eventId",
            id.toString(),
            "attemptId",
            attemptId.toString(),
            "questionId",
            questionId.toString(),
            "occurredAt",
            time.toString(),
            "eventType",
            type,
            "schemaVersion",
            1,
            "payload",
            payload));
  }
}
