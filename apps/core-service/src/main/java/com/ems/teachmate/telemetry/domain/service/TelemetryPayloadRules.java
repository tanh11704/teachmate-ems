package com.ems.teachmate.telemetry.domain.service;

import com.ems.teachmate.telemetry.domain.model.RejectionCode;
import com.ems.teachmate.telemetry.domain.model.TelemetryEvent;
import com.ems.teachmate.telemetry.domain.model.TelemetryEventType;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class TelemetryPayloadRules {
  private static final int VERSION = 1;
  private static final int MAX_CHOICE_LENGTH = 64;
  private static final int MAX_CHOICE_COUNT = 20;
  private static final long MAX_ELAPSED_MS = 604_800_000;
  private static final Map<TelemetryEventType, Set<String>> REQUIRED =
      Map.of(
          TelemetryEventType.QUESTION_OPENED,
              Set.of("attemptId", "questionId", "index", "timestamp"),
          TelemetryEventType.ANSWER_SELECTED, Set.of("attemptId", "questionId", "value", "elapsed"),
          TelemetryEventType.ANSWER_CHANGED, Set.of("from", "to", "elapsed", "remainingTime"),
          TelemetryEventType.QUESTION_FLAGGED, Set.of("questionId", "elapsed"),
          TelemetryEventType.QUESTION_REVISITED, Set.of("questionId", "revisitCount"),
          TelemetryEventType.QUESTION_SKIPPED, Set.of("questionId", "elapsed"));
  private static final Map<TelemetryEventType, Set<String>> OPTIONAL =
      Map.of(
          TelemetryEventType.ANSWER_CHANGED, Set.of("attemptId", "questionId"),
          TelemetryEventType.QUESTION_FLAGGED, Set.of("attemptId", "flagged"),
          TelemetryEventType.QUESTION_REVISITED, Set.of("attemptId", "elapsed"),
          TelemetryEventType.QUESTION_SKIPPED, Set.of("attemptId"));

  private TelemetryPayloadRules() {}

  public static Optional<RejectionCode> validate(TelemetryEvent event) {
    if (event.schemaVersion() != VERSION) {
      return Optional.of(RejectionCode.UNSUPPORTED_SCHEMA_VERSION);
    }

    Map<String, Object> payload = event.payload();
    Set<String> required = REQUIRED.get(event.type());
    Set<String> optional = OPTIONAL.getOrDefault(event.type(), Set.of());
    if (!payload.keySet().containsAll(required)
        || payload.keySet().stream()
            .anyMatch(key -> !required.contains(key) && !optional.contains(key))) {
      return Optional.of(RejectionCode.INVALID_PAYLOAD);
    }

    for (Map.Entry<String, Object> field : payload.entrySet()) {
      String key = field.getKey();
      Object value = field.getValue();
      if (!validValue(key, value)) return Optional.of(RejectionCode.INVALID_PAYLOAD);
    }
    if (mismatched(payload, "attemptId", event.attemptId())
        || mismatched(payload, "questionId", event.questionId())) {
      return Optional.of(RejectionCode.IDENTIFIER_MISMATCH);
    }
    return Optional.empty();
  }

  public static boolean choicesInSnapshot(TelemetryEvent event, Set<String> allowedKeys) {
    return switch (event.type()) {
      case ANSWER_SELECTED -> knownChoices(event.payload().get("value"), allowedKeys);
      case ANSWER_CHANGED ->
          knownChoices(event.payload().get("from"), allowedKeys)
              && knownChoices(event.payload().get("to"), allowedKeys);
      default -> true;
    };
  }

  private static boolean validValue(String key, Object value) {
    return switch (key) {
      case "attemptId", "questionId" -> value instanceof String;
      case "elapsed" -> numberBetween(value, 0, MAX_ELAPSED_MS);
      case "remainingTime" -> numberBetween(value, 0, Double.MAX_VALUE);
      case "index" -> integerBetween(value, 1, 200);
      case "revisitCount" -> integerBetween(value, 1, Double.MAX_VALUE);
      case "flagged" -> value instanceof Boolean;
      case "timestamp" -> isInstant(value);
      case "value" -> value == null || choiceValue(value);
      case "from", "to" -> choiceValue(value);
      default -> false;
    };
  }

  private static boolean mismatched(Map<String, Object> payload, String key, UUID expected) {
    return payload.get(key) instanceof String id && !expected.toString().equalsIgnoreCase(id);
  }

  private static boolean numberBetween(Object value, double min, double max) {
    return value instanceof Number number
        && number.doubleValue() >= min
        && number.doubleValue() <= max;
  }

  private static boolean integerBetween(Object value, double min, double max) {
    return numberBetween(value, min, max)
        && value instanceof Number number
        && number.doubleValue() == Math.rint(number.doubleValue());
  }

  private static boolean choiceValue(Object value) {
    return shortString(value)
        || value instanceof List<?> items
            && items.size() <= MAX_CHOICE_COUNT
            && items.stream().allMatch(TelemetryPayloadRules::shortString);
  }

  private static boolean shortString(Object value) {
    return value instanceof String text
        && text.codePointCount(0, text.length()) <= MAX_CHOICE_LENGTH;
  }

  private static boolean knownChoices(Object value, Set<String> allowedKeys) {
    if (value == null) return true;
    if (value instanceof List<?> items) return allowedKeys.containsAll(items);
    return allowedKeys.contains(value);
  }

  private static boolean isInstant(Object value) {
    if (!(value instanceof String text)) return false;
    try {
      String canonical = Instant.parse(text).toString();
      // The envelope payload uses an RFC 3339 date-time with a four-digit year.
      return canonical.charAt(4) == '-';
    } catch (DateTimeParseException exception) {
      return false;
    }
  }
}
