package com.ems.teachmate.moderation.domain.model;

import com.ems.teachmate.moderation.domain.exception.ModerationStateConflictException;
import java.time.Instant;
import java.util.UUID;

public record ModerationCase(
    UUID id,
    ModerationTargetType targetType,
    UUID targetId,
    CaseStatus status,
    int reportCount,
    Instant openedAt,
    Instant resolvedAt,
    int version) {

  public ModerationCase resolve(ModerationAction action, int expectedVersion, Instant now) {
    if (status != CaseStatus.OPEN
        || version != expectedVersion
        || action == ModerationAction.REVERSE) {
      throw new ModerationStateConflictException();
    }
    CaseStatus next =
        action == ModerationAction.DISMISS ? CaseStatus.DISMISSED : CaseStatus.RESOLVED;
    return new ModerationCase(
        id, targetType, targetId, next, reportCount, openedAt, now, version + 1);
  }
}
