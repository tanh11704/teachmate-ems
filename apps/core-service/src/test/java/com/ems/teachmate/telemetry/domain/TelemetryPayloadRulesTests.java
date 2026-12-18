package com.ems.teachmate.telemetry.domain;

import static com.ems.teachmate.telemetry.domain.model.RejectionCode.*;
import static com.ems.teachmate.telemetry.domain.model.TelemetryEventType.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.telemetry.domain.model.TelemetryEvent;
import com.ems.teachmate.telemetry.domain.model.TelemetryEventType;
import com.ems.teachmate.telemetry.domain.service.TelemetryPayloadRules;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TelemetryPayloadRulesTests {
  private final UUID attempt = UUID.randomUUID();
  private final UUID question = UUID.randomUUID();
  private final Instant now = Instant.parse("2026-12-13T10:00:00Z");

  @Test
  void validatesAllSixWireTypes() {
    assertThat(TelemetryPayloadRules.validate(event(QUESTION_OPENED, 1, opened()))).isEmpty();
    Map<String, Object> selected = selected();
    selected.put("value", null);
    assertThat(TelemetryPayloadRules.validate(event(ANSWER_SELECTED, 1, selected))).isEmpty();
    assertThat(
            TelemetryPayloadRules.validate(
                event(
                    ANSWER_CHANGED,
                    1,
                    Map.of("from", "A", "to", "B", "elapsed", 0.5, "remainingTime", 42))))
        .isEmpty();
    assertThat(
            TelemetryPayloadRules.validate(
                event(
                    QUESTION_FLAGGED,
                    1,
                    Map.of("questionId", question.toString(), "elapsed", 0, "flagged", false))))
        .isEmpty();
    assertThat(
            TelemetryPayloadRules.validate(
                event(
                    QUESTION_REVISITED,
                    1,
                    Map.of("questionId", question.toString(), "revisitCount", 1, "elapsed", 0))))
        .isEmpty();
    assertThat(
            TelemetryPayloadRules.validate(
                event(
                    QUESTION_SKIPPED, 1, Map.of("questionId", question.toString(), "elapsed", 0))))
        .isEmpty();
  }

  @Test
  void rejectsUnknownMissingAndInvalidPayloadFields() {
    Map<String, Object> payload = opened();
    payload.remove("timestamp");
    assertThat(TelemetryPayloadRules.validate(event(QUESTION_OPENED, 1, payload)))
        .contains(INVALID_PAYLOAD);
    payload.put("timestamp", now.toString());
    payload.put("index", 0);
    assertThat(TelemetryPayloadRules.validate(event(QUESTION_OPENED, 1, payload)))
        .contains(INVALID_PAYLOAD);
    payload.put("index", 1);
    payload.put("studentId", UUID.randomUUID().toString());
    assertThat(TelemetryPayloadRules.validate(event(QUESTION_OPENED, 1, payload)))
        .contains(INVALID_PAYLOAD);

    Map<String, Object> selected = selected();
    selected.put("value", "x".repeat(65));
    assertThat(TelemetryPayloadRules.validate(event(ANSWER_SELECTED, 1, selected)))
        .contains(INVALID_PAYLOAD);
    selected.put("value", Collections.nCopies(21, "A"));
    assertThat(TelemetryPayloadRules.validate(event(ANSWER_SELECTED, 1, selected)))
        .contains(INVALID_PAYLOAD);
    selected.put("value", "A");
    selected.put("elapsed", -1);
    assertThat(TelemetryPayloadRules.validate(event(ANSWER_SELECTED, 1, selected)))
        .contains(INVALID_PAYLOAD);
    selected.put("elapsed", 0);
    selected.put("attemptId", UUID.randomUUID().toString());
    assertThat(TelemetryPayloadRules.validate(event(ANSWER_SELECTED, 1, selected)))
        .contains(IDENTIFIER_MISMATCH);
    assertThat(TelemetryPayloadRules.validate(event(ANSWER_SELECTED, 2, selected)))
        .contains(UNSUPPORTED_SCHEMA_VERSION);
  }

  @Test
  void stringsWithinTheSizeLimitStillNeedSnapshotChoiceKeys() {
    Map<String, Object> selected = selected();
    selected.put("value", "student@example.test");
    TelemetryEvent event = event(ANSWER_SELECTED, 1, selected);
    assertThat(TelemetryPayloadRules.validate(event)).isEmpty();
    assertThat(TelemetryPayloadRules.choicesInSnapshot(event, Set.of("A", "B"))).isFalse();
    selected.put("value", "A");
    assertThat(
            TelemetryPayloadRules.choicesInSnapshot(
                event(ANSWER_SELECTED, 1, selected), Set.of("A", "B")))
        .isTrue();
  }

  private Map<String, Object> opened() {
    return new HashMap<>(
        Map.of(
            "attemptId",
            attempt.toString(),
            "questionId",
            question.toString(),
            "index",
            1,
            "timestamp",
            now.toString()));
  }

  private Map<String, Object> selected() {
    return new HashMap<>(
        Map.of(
            "attemptId",
            attempt.toString(),
            "questionId",
            question.toString(),
            "elapsed",
            1,
            "value",
            "A"));
  }

  private TelemetryEvent event(TelemetryEventType type, int version, Map<String, Object> payload) {
    return new TelemetryEvent(UUID.randomUUID(), type, version, attempt, question, now, payload);
  }
}
