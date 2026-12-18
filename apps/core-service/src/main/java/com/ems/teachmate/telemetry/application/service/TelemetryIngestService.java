package com.ems.teachmate.telemetry.application.service;

import com.ems.teachmate.attempt.application.port.in.AttemptTelemetryAccess.TelemetryAttempt;
import com.ems.teachmate.attempt.application.port.in.QuestionUsageRecorder;
import com.ems.teachmate.events.DomainEventEnvelope;
import com.ems.teachmate.events.application.port.out.ExternalDomainEventPublisher;
import com.ems.teachmate.questionbank.application.query.QuestionVersionRef;
import com.ems.teachmate.telemetry.application.port.in.IngestTelemetryBatch;
import com.ems.teachmate.telemetry.application.port.out.TelemetryAttempts;
import com.ems.teachmate.telemetry.application.port.out.TelemetryConsent;
import com.ems.teachmate.telemetry.application.port.out.TelemetryReceiptStore;
import com.ems.teachmate.telemetry.application.port.out.TelemetryReceiptStore.Identity;
import com.ems.teachmate.telemetry.domain.model.RejectionCode;
import com.ems.teachmate.telemetry.domain.model.TelemetryEvent;
import com.ems.teachmate.telemetry.domain.model.TelemetryEventType;
import com.ems.teachmate.telemetry.domain.service.TelemetryPayloadRules;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

@Service
public class TelemetryIngestService implements IngestTelemetryBatch {
  private static final Set<String> EVENT_FIELDS =
      Set.of(
          "eventId",
          "eventType",
          "schemaVersion",
          "attemptId",
          "questionId",
          "occurredAt",
          "payload");

  private final TelemetryAttempts attempts;
  private final TelemetryConsent consent;
  private final TelemetryReceiptStore receipts;
  private final ExternalDomainEventPublisher publisher;
  private final QuestionUsageRecorder usage;
  private final TransactionOperations transactions;
  private final Duration clockSkew;

  public TelemetryIngestService(
      TelemetryAttempts attempts,
      TelemetryConsent consent,
      TelemetryReceiptStore receipts,
      ExternalDomainEventPublisher publisher,
      QuestionUsageRecorder usage,
      TransactionOperations transactions,
      @Value("${teachmate.telemetry.clock-skew:PT5M}") Duration clockSkew) {
    this.attempts = attempts;
    this.consent = consent;
    this.receipts = receipts;
    this.publisher = publisher;
    this.usage = usage;
    this.transactions = transactions;
    this.clockSkew = clockSkew;
  }

  @Override
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public Receipt ingest(TenantContext tenant, List<RawEvent> events, Instant receivedAt) {
    List<Rejection> rejections = new ArrayList<>();
    Map<UUID, Optional<TelemetryAttempt>> snapshots = new HashMap<>();
    List<Candidate> candidates = new ArrayList<>();
    for (int index = 0; index < events.size(); index++) {
      Parsed parsed = parse(events.get(index));
      if (parsed.code() != null) {
        rejections.add(new Rejection(index, parsed.eventId(), parsed.code()));
        continue;
      }

      TelemetryEvent event = parsed.event();
      TelemetryAttempt attempt =
          snapshots
              .computeIfAbsent(event.attemptId(), id -> attempts.findOwned(tenant, id))
              .orElse(null);
      RejectionCode invalid = validateSnapshot(tenant, event, attempt, receivedAt);
      if (invalid != null) {
        rejections.add(new Rejection(index, event.eventId(), invalid));
      } else {
        candidates.add(new Candidate(index, event, attempt));
      }
    }

    if (candidates.isEmpty()) return result(events.size(), 0, rejections);
    UUID studentId = candidates.getFirst().attempt().studentId();
    // The eligibility service serializes consent changes for this student. Release that lock
    // before claiming event IDs or writing outbox rows because CBT uses the same consent lock.
    if (!Boolean.TRUE.equals(transactions.execute(status -> consent.allowed(studentId)))) {
      candidates.forEach(
          candidate -> rejections.add(candidate.reject(RejectionCode.ANALYTICS_NOT_PERMITTED)));
      return result(events.size(), 0, rejections);
    }

    return transactions.execute(
        status -> {
          int duplicates = deliver(tenant, studentId, receivedAt, candidates, rejections);
          return result(events.size(), duplicates, rejections);
        });
  }

  private int deliver(
      TenantContext tenant,
      UUID studentId,
      Instant receivedAt,
      List<Candidate> candidates,
      List<Rejection> rejections) {
    Map<UUID, Candidate> firstById = new LinkedHashMap<>();
    for (Candidate candidate : candidates) {
      firstById.putIfAbsent(candidate.event().eventId(), candidate);
    }
    List<TelemetryReceiptStore.Receipt> requested =
        firstById.values().stream()
            .map(
                candidate ->
                    new TelemetryReceiptStore.Receipt(
                        candidate.event().eventId(),
                        candidate.identity(),
                        candidate.event().occurredAt()))
            .toList();
    Set<UUID> claimed = receipts.claim(studentId, requested, receivedAt, tenant.correlationId());

    // A failed claim may have waited for a concurrent transaction. This new statement
    // can see its committed receipt. Other accounts' rows remain outside the lookup.
    Set<UUID> unclaimed = new HashSet<>(firstById.keySet());
    unclaimed.removeAll(claimed);
    Set<UUID> attemptWorkspaces =
        candidates.stream()
            .map(candidate -> candidate.attempt().workspaceId())
            .collect(Collectors.toSet());
    Map<UUID, Identity> existing =
        unclaimed.isEmpty() ? Map.of() : receipts.find(attemptWorkspaces, studentId, unclaimed);
    Map<UUID, Identity> accepted = new HashMap<>(existing);
    for (UUID eventId : claimed) {
      Candidate candidate = firstById.get(eventId);
      if (publish(candidate, tenant, receivedAt)) {
        accepted.put(eventId, candidate.identity());
      } else {
        receipts.release(candidate.attempt().workspaceId(), studentId, eventId);
      }
    }

    int duplicates = 0;
    for (Candidate candidate : candidates) {
      UUID eventId = candidate.event().eventId();
      if (!candidate.identity().equals(accepted.get(eventId))) {
        rejections.add(candidate.reject(RejectionCode.EVENT_ID_CONFLICT));
      } else if (!claimed.contains(eventId) || firstById.get(eventId) != candidate) {
        duplicates++;
      }
    }
    return duplicates;
  }

  private boolean publish(Candidate candidate, TenantContext tenant, Instant receivedAt) {
    TelemetryEvent event = candidate.event();
    TelemetryAttempt attempt = candidate.attempt();
    Map<String, Object> payload = new LinkedHashMap<>(event.payload());
    payload.put("attemptId", attempt.attemptId().toString());
    payload.put("questionId", event.questionId().toString());
    if (event.type() == TelemetryEventType.QUESTION_OPENED) {
      payload.put("timestamp", Instant.parse((String) payload.get("timestamp")).toString());
    }
    if (!publisher.publishIfAbsent(
        new DomainEventEnvelope(
            event.eventId(),
            event.type().wire(),
            event.schemaVersion(),
            attempt.workspaceId(),
            attempt.attemptId(),
            event.occurredAt(),
            receivedAt,
            tenant.correlationId(),
            null,
            "core-service",
            payload))) {
      return false;
    }
    if (event.type() == TelemetryEventType.QUESTION_OPENED) {
      usage.recordOpened(
          attempt.workspaceId(),
          attempt.attemptId(),
          new QuestionVersionRef(
              event.questionId(), attempt.questionVersions().get(event.questionId())),
          event.eventId(),
          event.occurredAt());
    }
    return true;
  }

  private RejectionCode validateSnapshot(
      TenantContext tenant, TelemetryEvent event, TelemetryAttempt attempt, Instant receivedAt) {
    if (attempt == null || !tenant.accountId().equals(attempt.studentId())) {
      return RejectionCode.ATTEMPT_NOT_FOUND;
    }
    if (!attempt.questionVersions().containsKey(event.questionId())) {
      return RejectionCode.QUESTION_NOT_IN_ATTEMPT;
    }
    if (!TelemetryPayloadRules.choicesInSnapshot(
        event, attempt.choiceKeys().getOrDefault(event.questionId(), Set.of()))) {
      return RejectionCode.INVALID_PAYLOAD;
    }
    Instant upper = receivedAt.isBefore(attempt.deadline()) ? receivedAt : attempt.deadline();
    return event.occurredAt().isBefore(attempt.startedAt().minus(clockSkew))
            || event.occurredAt().isAfter(upper.plus(clockSkew))
        ? RejectionCode.OCCURRED_AT_OUT_OF_RANGE
        : null;
  }

  private static Parsed parse(RawEvent raw) {
    if (!(raw.value() instanceof Map<?, ?> fields)) {
      return Parsed.rejected(null, RejectionCode.INVALID_EVENT);
    }
    UUID eventId = uuid(fields.get("eventId"));
    UUID attemptId = uuid(fields.get("attemptId"));
    UUID questionId = uuid(fields.get("questionId"));
    Instant occurredAt = instant(fields.get("occurredAt"));
    if (!fields.keySet().equals(EVENT_FIELDS)
        || eventId == null
        || attemptId == null
        || questionId == null
        || occurredAt == null
        || !(fields.get("eventType") instanceof String wire)
        || !(fields.get("schemaVersion") instanceof Number version)
        || !Double.isFinite(version.doubleValue())
        || version.doubleValue() != Math.rint(version.doubleValue())) {
      return Parsed.rejected(eventId, RejectionCode.INVALID_EVENT);
    }

    TelemetryEventType type = TelemetryEventType.fromWire(wire).orElse(null);
    if (type == null) return Parsed.rejected(eventId, RejectionCode.UNSUPPORTED_EVENT_TYPE);
    if (version.doubleValue() > Integer.MAX_VALUE || version.doubleValue() < Integer.MIN_VALUE) {
      return Parsed.rejected(eventId, RejectionCode.UNSUPPORTED_SCHEMA_VERSION);
    }
    if (!(fields.get("payload") instanceof Map<?, ?> payload)) {
      return Parsed.rejected(eventId, RejectionCode.INVALID_PAYLOAD);
    }
    Map<String, Object> values = new LinkedHashMap<>();
    for (Map.Entry<?, ?> field : payload.entrySet()) {
      if (!(field.getKey() instanceof String key)) {
        return Parsed.rejected(eventId, RejectionCode.INVALID_PAYLOAD);
      }
      values.put(key, field.getValue());
    }
    TelemetryEvent event =
        new TelemetryEvent(
            eventId, type, version.intValue(), attemptId, questionId, occurredAt, values);
    return new Parsed(eventId, event, TelemetryPayloadRules.validate(event).orElse(null));
  }

  private static UUID uuid(Object value) {
    if (!(value instanceof String text) || text.length() != 36) return null;
    try {
      UUID id = UUID.fromString(text);
      return id.toString().equalsIgnoreCase(text) ? id : null;
    } catch (IllegalArgumentException exception) {
      return null;
    }
  }

  private static Instant instant(Object value) {
    if (!(value instanceof String text)) return null;
    try {
      return Instant.parse(text);
    } catch (DateTimeParseException exception) {
      return null;
    }
  }

  private static Receipt result(int size, int duplicates, List<Rejection> rejections) {
    rejections.sort(Comparator.comparingInt(Rejection::index));
    return new Receipt(size - rejections.size(), duplicates, rejections.size(), rejections);
  }

  private record Candidate(int index, TelemetryEvent event, TelemetryAttempt attempt) {
    Identity identity() {
      return new Identity(attempt.workspaceId(), event.attemptId(), event.type());
    }

    Rejection reject(RejectionCode code) {
      return new Rejection(index, event.eventId(), code);
    }
  }

  private record Parsed(UUID eventId, TelemetryEvent event, RejectionCode code) {
    static Parsed rejected(UUID eventId, RejectionCode code) {
      return new Parsed(eventId, null, code);
    }
  }
}
