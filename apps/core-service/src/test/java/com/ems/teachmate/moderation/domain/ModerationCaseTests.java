package com.ems.teachmate.moderation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.moderation.domain.exception.*;
import com.ems.teachmate.moderation.domain.model.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ModerationCaseTests {
  private final Instant now = Instant.parse("2026-12-05T00:00:00Z");
  private final UUID target = UUID.randomUUID();
  private final UUID moderator = UUID.randomUUID();
  private final ModerationCase open =
      new ModerationCase(
          UUID.randomUUID(),
          ModerationTargetType.ACCOUNT,
          target,
          CaseStatus.OPEN,
          1,
          now,
          null,
          1);

  @Test
  void closesWithExpectedVersionAndCannotResolveAgain() {
    ModerationCase resolved = open.resolve(ModerationAction.WARN, 1, now);
    assertThat(resolved.status()).isEqualTo(CaseStatus.RESOLVED);
    assertThat(resolved.version()).isEqualTo(2);
    assertThat(resolved.resolvedAt()).isEqualTo(now);
    assertThat(open.resolve(ModerationAction.DISMISS, 1, now).status())
        .isEqualTo(CaseStatus.DISMISSED);
    assertThatThrownBy(() -> resolved.resolve(ModerationAction.LOCK, 2, now))
        .isInstanceOf(ModerationStateConflictException.class);
    assertThatThrownBy(() -> open.resolve(ModerationAction.LOCK, 0, now))
        .isInstanceOf(ModerationStateConflictException.class);
  }

  @Test
  void restrictsAppealToTheTargetAndSanctionedActions() {
    Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    assertThatThrownBy(
            () -> Appeal.submit(decision(ModerationAction.DISMISS), target, target, "Mẫu", clock))
        .isInstanceOf(AppealNotAllowedException.class);
    assertThatThrownBy(
            () -> Appeal.submit(decision(ModerationAction.REVERSE), target, target, "Mẫu", clock))
        .isInstanceOf(AppealNotAllowedException.class);
    assertThatThrownBy(
            () ->
                Appeal.submit(
                    decision(ModerationAction.WARN), target, UUID.randomUUID(), "Mẫu", clock))
        .isInstanceOf(AppealNotAllowedException.class);
  }

  @Test
  void closesWindowAtFourteenDays() {
    ModerationDecision decision = decision(ModerationAction.WARN);
    Instant deadline = Instant.parse("2026-12-19T00:00:00Z");
    assertThat(decision.appealDeadline()).isEqualTo(deadline);
    Appeal appeal =
        Appeal.submit(
            decision,
            target,
            target,
            "Mẫu",
            Clock.fixed(deadline.minusNanos(1000), ZoneOffset.UTC));
    assertThat(appeal.status()).isEqualTo(AppealStatus.OPEN);
    assertThatThrownBy(
            () ->
                Appeal.submit(
                    decision, target, target, "Mẫu", Clock.fixed(deadline, ZoneOffset.UTC)))
        .isInstanceOfSatisfying(
            AppealNotAllowedException.class, error -> assertThat(error.windowClosed()).isTrue());
  }

  @Test
  void preventsOriginalModeratorAndAppellantFromResolvingAppeal() {
    ModerationDecision decision = decision(ModerationAction.WARN);
    Appeal appeal =
        Appeal.submit(decision, target, target, "Mẫu", Clock.fixed(now, ZoneOffset.UTC));
    assertThatThrownBy(() -> appeal.resolve(decision, moderator, AppealOutcome.UPHOLD, "Mẫu", now))
        .isInstanceOf(ModerationAccessDeniedException.class);
    assertThatThrownBy(() -> appeal.resolve(decision, target, AppealOutcome.UPHOLD, "Mẫu", now))
        .isInstanceOf(ModerationAccessDeniedException.class);
    Appeal resolved =
        appeal.resolve(decision, UUID.randomUUID(), AppealOutcome.OVERTURN, "Mẫu", now);
    assertThat(resolved.status()).isEqualTo(AppealStatus.OVERTURNED);
    assertThatThrownBy(
            () -> resolved.resolve(decision, UUID.randomUUID(), AppealOutcome.UPHOLD, "Mẫu", now))
        .isInstanceOf(ModerationStateConflictException.class);
  }

  private ModerationDecision decision(ModerationAction action) {
    return new ModerationDecision(
        UUID.randomUUID(), open.id(), moderator, action, "Mẫu", null, null, "test", now);
  }
}
