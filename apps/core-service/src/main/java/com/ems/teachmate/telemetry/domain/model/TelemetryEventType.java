package com.ems.teachmate.telemetry.domain.model;

import java.util.Optional;

public enum TelemetryEventType {
  QUESTION_OPENED("question.opened"),
  ANSWER_SELECTED("answer.selected"),
  ANSWER_CHANGED("answer.changed"),
  QUESTION_FLAGGED("question.flagged"),
  QUESTION_REVISITED("question.revisited"),
  QUESTION_SKIPPED("question.skipped");

  private final String wire;

  TelemetryEventType(String wire) {
    this.wire = wire;
  }

  public String wire() {
    return wire;
  }

  public static Optional<TelemetryEventType> fromWire(String wire) {
    for (TelemetryEventType type : values()) {
      if (type.wire.equals(wire)) return Optional.of(type);
    }
    return Optional.empty();
  }
}
