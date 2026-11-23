package com.ems.teachmate.subscription.domain;

import static com.ems.teachmate.subscription.domain.model.SubscriberKind.PERSONAL;
import static com.ems.teachmate.subscription.domain.model.SubscriptionChangeType.ACTIVATED;
import static com.ems.teachmate.subscription.domain.model.SubscriptionChangeType.CANCELLED;
import static com.ems.teachmate.subscription.domain.model.SubscriptionChangeType.EXPIRED;
import static com.ems.teachmate.subscription.domain.model.SubscriptionChangeType.PAUSED;
import static com.ems.teachmate.subscription.domain.model.SubscriptionChangeType.RENEWED;
import static com.ems.teachmate.subscription.domain.model.SubscriptionChangeType.RESUMED;
import static com.ems.teachmate.subscription.domain.model.SubscriptionChangeType.TRIAL_STARTED;
import static com.ems.teachmate.subscription.domain.model.SubscriptionStatus.ACTIVE;
import static com.ems.teachmate.subscription.domain.model.SubscriptionStatus.TRIAL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.subscription.domain.exception.InvalidSubscriptionDataException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionRevisionConflictException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionTransitionException;
import com.ems.teachmate.subscription.domain.model.Subscription;
import com.ems.teachmate.subscription.domain.model.SubscriptionChangeType;
import com.ems.teachmate.subscription.domain.model.SubscriptionStatus;
import com.ems.teachmate.subscription.domain.model.SubscriptionTerm;
import com.ems.teachmate.subscription.domain.model.SubscriptionTransition;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

class SubscriptionTest {
  private static final Instant NOW = Instant.parse("2026-11-18T00:00:00.123456Z");
  private static final Instant END = NOW.plusSeconds(86400);
  private static final Instant LIMIT = Instant.parse("2029-11-18T00:00:00.123456Z");
  private static final UUID ID = UUID.randomUUID();
  private static final List<SubscriptionChangeType> COMMANDS =
      List.of(
          ACTIVATED, RENEWED,
          PAUSED, RESUMED,
          CANCELLED, EXPIRED);

  static Stream<Arguments> transitions() {
    List<Arguments> cases = new ArrayList<>();
    String[] table = {
      "ACTIVATED:TRIAL:ACTIVE",
      "RENEWED:ACTIVE:ACTIVE",
      "PAUSED:ACTIVE:PAUSED",
      "RESUMED:PAUSED:ACTIVE",
      "CANCELLED:TRIAL ACTIVE PAUSED:CANCELLED",
      "EXPIRED:TRIAL ACTIVE PAUSED:EXPIRED"
    };
    for (SubscriptionStatus source : SubscriptionStatus.values()) {
      for (String row : table) {
        String[] columns = row.split(":");
        SubscriptionChangeType command = SubscriptionChangeType.valueOf(columns[0]);
        for (long offset : List.of(-1L, 0L, 1L)) {
          boolean allowed =
              columns[1].contains(source.name()) && (command == EXPIRED ? offset >= 0 : offset < 0);
          cases.add(
              Arguments.of(
                  source, command, offset, SubscriptionStatus.valueOf(columns[2]), allowed));
        }
      }
    }
    return cases.stream();
  }

  @ParameterizedTest
  @MethodSource("transitions")
  void enforcesEverySourceAndCommandBeforeAtAndAfterExpiry(
      SubscriptionStatus source,
      SubscriptionChangeType command,
      long offset,
      SubscriptionStatus target,
      boolean allowed) {
    Subscription value = restored(source);
    Instant at = END.plusSeconds(offset);
    assertThatThrownBy(() -> execute(value, command, -1, "", at))
        .isInstanceOf(SubscriptionRevisionConflictException.class);
    assertThatThrownBy(() -> value.activate(null, 1, "", at))
        .isInstanceOf(SubscriptionRevisionConflictException.class);
    assertThatThrownBy(() -> value.renew(null, 1, "", at))
        .isInstanceOf(SubscriptionRevisionConflictException.class);
    unchanged(value, source);
    if (!allowed) {
      assertThatThrownBy(() -> execute(value, command, 0, " Lý do ", at))
          .isInstanceOf(SubscriptionTransitionException.class);
      unchanged(value, source);
      return;
    }
    SubscriptionTransition result = execute(value, command, 0, " Lý do ", at);
    assertThat(result).isEqualTo(new SubscriptionTransition(command, source, target, "Lý do", at));
    assertThat(value.status()).isEqualTo(target);
    assertThat(value.revision()).isEqualTo(1);
    assertThat(value.endedAt()).isEqualTo(command == EXPIRED ? END : target.isOpen() ? null : at);
    assertThat(value.term())
        .isEqualTo(
            switch (command) {
              case ACTIVATED -> new SubscriptionTerm(at, END.plusSeconds(86400));
              case RENEWED -> new SubscriptionTerm(END, END.plusSeconds(86400));
              default -> new SubscriptionTerm(NOW, END);
            });
  }

  @ParameterizedTest
  @CsvSource({"86399,false", "86400,true", "2592000,true", "7776000,true", "7776001,false"})
  void enforcesTrialDayBounds(long seconds, boolean valid) {
    if (!valid) {
      assertThatThrownBy(() -> trial(NOW.plusSeconds(seconds)))
          .isInstanceOf(InvalidSubscriptionDataException.class)
          .hasFieldOrPropertyWithValue("field", "trialEndsAt");
      return;
    }
    assertThat(trial(NOW.plusSeconds(seconds)).subscription().term())
        .isEqualTo(new SubscriptionTerm(NOW, NOW.plusSeconds(seconds)));
  }

  @Test
  void factoriesReturnAuditTransitionsAndNormalizeMicroseconds() {
    Subscription.Opened trial = trial(null);
    assertThat(trial.subscription().term())
        .isEqualTo(new SubscriptionTerm(NOW, NOW.plusSeconds(2592000)));
    assertThat(trial.transition())
        .isEqualTo(new SubscriptionTransition(TRIAL_STARTED, null, TRIAL, "Lý do", NOW));
    Subscription.Opened active =
        Subscription.activateNew(
            ID, ID, PERSONAL, ID, END.plusNanos(789), " Lý do ", NOW.plusNanos(789));
    assertThat(active.transition())
        .isEqualTo(new SubscriptionTransition(ACTIVATED, null, ACTIVE, "Lý do", NOW));
    Subscription value = active.subscription();
    assertThat(value.id()).isEqualTo(ID);
    assertThat(value.workspaceId()).isEqualTo(ID);
    assertThat(value.kind()).isEqualTo(PERSONAL);
    assertThat(value.planId()).isEqualTo(ID);
    unchanged(value, ACTIVE);
  }

  static Stream<Arguments> activeEnds() {
    return Stream.of(
        Arguments.of(null, false),
        Arguments.of(NOW.minusNanos(1000), false),
        Arguments.of(NOW, false),
        Arguments.of(NOW.plusNanos(1000), true),
        Arguments.of(LIMIT, true),
        Arguments.of(LIMIT.plusNanos(1000), false));
  }

  @ParameterizedTest
  @MethodSource("activeEnds")
  void enforcesActiveEndBoundsForNewAndTrialActivation(Instant end, boolean valid) {
    Subscription value = restored(TRIAL);
    if (valid) {
      assertThat(active(end, "Lý do").subscription().term())
          .isEqualTo(new SubscriptionTerm(NOW, end));
      value.activate(end, 0, "Lý do", NOW);
      assertThat(value.term()).isEqualTo(new SubscriptionTerm(NOW, end));
    } else {
      assertThatThrownBy(() -> active(end, "Lý do"))
          .isInstanceOf(InvalidSubscriptionDataException.class)
          .hasFieldOrPropertyWithValue("field", "termEndsAt");
      assertThatThrownBy(() -> value.activate(end, 0, "Lý do", NOW))
          .isInstanceOf(InvalidSubscriptionDataException.class)
          .hasFieldOrPropertyWithValue("field", "termEndsAt");
      unchanged(value, TRIAL);
    }
  }

  @Test
  void renewalRejectsOldOrExcessiveEndsAndStaleReplay() {
    Subscription value = restored(ACTIVE);
    for (Instant end : List.of(NOW, END.minusNanos(1000), END, LIMIT.plusNanos(1000))) {
      assertThatThrownBy(() -> value.renew(end, 0, "Lý do", NOW))
          .isInstanceOf(InvalidSubscriptionDataException.class)
          .hasFieldOrPropertyWithValue("field", "termEndsAt");
      unchanged(value, ACTIVE);
    }
    value.renew(LIMIT, 0, "Lý do", NOW);
    assertThat(value.term()).isEqualTo(new SubscriptionTerm(END, LIMIT));
    assertThatThrownBy(() -> value.renew(LIMIT, 0, "Lý do", NOW))
        .isInstanceOf(SubscriptionRevisionConflictException.class);
    assertThat(value.revision()).isEqualTo(1);
  }

  @ParameterizedTest
  @EnumSource(SubscriptionStatus.class)
  void resolvesEffectiveBoundariesWithoutMutatingStoredStatus(SubscriptionStatus source) {
    Subscription value = restored(source);
    assertThat(source.isOpen())
        .isEqualTo(source != SubscriptionStatus.EXPIRED && source != SubscriptionStatus.CANCELLED);
    assertThat(source.grantsPlan()).isEqualTo(source == TRIAL || source == ACTIVE);
    assertThat(value.effectiveStatusAt(END.minusNanos(1000))).isEqualTo(source);
    for (Instant at : List.of(END, END.plusNanos(1000))) {
      assertThat(value.effectiveStatusAt(at))
          .isEqualTo(source.isOpen() ? SubscriptionStatus.EXPIRED : source);
    }
    unchanged(value, source);
    assertThatThrownBy(() -> restore(ID, source, source.isOpen() ? NOW : null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  static Stream<String> invalidReasons() {
    return Stream.of(null, "", " ", "\t", "A".repeat(501));
  }

  @ParameterizedTest
  @MethodSource("invalidReasons")
  void rejectsInvalidReasonsWithoutMutation(String reason) {
    for (SubscriptionChangeType command : COMMANDS) {
      SubscriptionStatus source =
          command == ACTIVATED ? TRIAL : command == RESUMED ? SubscriptionStatus.PAUSED : ACTIVE;
      Subscription value = restored(source);
      assertThatThrownBy(() -> execute(value, command, 0, reason, command == EXPIRED ? END : NOW))
          .isInstanceOf(InvalidSubscriptionDataException.class)
          .hasMessage("Lý do phải có từ 1 đến 500 ký tự.")
          .hasFieldOrPropertyWithValue("field", "reason");
      unchanged(value, source);
    }
    assertThatThrownBy(() -> Subscription.startTrial(ID, ID, PERSONAL, ID, null, reason, NOW))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "reason");
    assertThatThrownBy(() -> active(END, reason))
        .isInstanceOf(InvalidSubscriptionDataException.class)
        .hasFieldOrPropertyWithValue("field", "reason");
  }

  @Test
  void acceptsReasonLengthBoundariesAndRejectsBrokenConstruction() {
    for (String reason : List.of(" A ", " " + "A".repeat(500) + " ")) {
      assertThat(restored(ACTIVE).pause(0, reason, NOW).reason()).isEqualTo(reason.trim());
    }
    assertThatThrownBy(() -> restore(null, ACTIVE, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SubscriptionTerm(NOW, NOW))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SubscriptionTerm(null, END))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static Subscription.Opened trial(Instant end) {
    return Subscription.startTrial(ID, ID, PERSONAL, ID, end, " Lý do ", NOW);
  }

  private static Subscription.Opened active(Instant end, String reason) {
    return Subscription.activateNew(ID, ID, PERSONAL, ID, end, reason, NOW);
  }

  private static Subscription restored(SubscriptionStatus status) {
    return restore(ID, status, status.isOpen() ? null : NOW);
  }

  private static Subscription restore(UUID id, SubscriptionStatus status, Instant endedAt) {
    return Subscription.restore(
        id, ID, PERSONAL, ID, status, new SubscriptionTerm(NOW, END), endedAt, 0);
  }

  private static void unchanged(Subscription value, SubscriptionStatus source) {
    assertThat(value)
        .extracting(
            Subscription::status, Subscription::term, Subscription::endedAt, Subscription::revision)
        .containsExactly(source, new SubscriptionTerm(NOW, END), source.isOpen() ? null : NOW, 0);
  }

  private static SubscriptionTransition execute(
      Subscription value, SubscriptionChangeType command, int revision, String reason, Instant at) {
    return switch (command) {
      case ACTIVATED -> value.activate(END.plusSeconds(86400), revision, reason, at);
      case RENEWED -> value.renew(END.plusSeconds(86400), revision, reason, at);
      case PAUSED -> value.pause(revision, reason, at);
      case RESUMED -> value.resume(revision, reason, at);
      case CANCELLED -> value.cancel(revision, reason, at);
      case EXPIRED -> value.expire(revision, reason, at);
      default -> throw new AssertionError(command);
    };
  }
}
