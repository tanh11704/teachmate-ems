package com.ems.teachmate.moderation.domain.model;

import com.ems.teachmate.moderation.domain.exception.AppealNotAllowedException;
import com.ems.teachmate.moderation.domain.exception.ModerationAccessDeniedException;
import com.ems.teachmate.moderation.domain.exception.ModerationStateConflictException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

public record Appeal(
    UUID id,
    UUID decisionId,
    UUID appellantId,
    String statement,
    AppealStatus status,
    UUID resolverId,
    String resolutionReason,
    Instant createdAt,
    Instant resolvedAt) {

  public static Appeal submit(
      ModerationDecision decision, UUID targetId, UUID appellantId, String statement, Clock clock) {
    if (!targetId.equals(appellantId) || !decision.appealable()) {
      throw new AppealNotAllowedException();
    }
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    if (!now.isBefore(decision.appealDeadline())) {
      throw new AppealNotAllowedException(true);
    }
    return new Appeal(
        UUID.randomUUID(),
        decision.id(),
        appellantId,
        statement,
        AppealStatus.OPEN,
        null,
        null,
        now,
        null);
  }

  public Appeal resolve(
      ModerationDecision original,
      UUID resolver,
      AppealOutcome outcome,
      String reason,
      Instant now) {
    if (status != AppealStatus.OPEN) {
      throw new ModerationStateConflictException();
    }
    if (original.moderatorId().equals(resolver) || appellantId.equals(resolver)) {
      throw new ModerationAccessDeniedException();
    }
    AppealStatus next =
        outcome == AppealOutcome.UPHOLD ? AppealStatus.UPHELD : AppealStatus.OVERTURNED;
    return new Appeal(
        id, decisionId, appellantId, statement, next, resolver, reason, createdAt, now);
  }
}
