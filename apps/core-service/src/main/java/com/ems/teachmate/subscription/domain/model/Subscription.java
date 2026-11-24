package com.ems.teachmate.subscription.domain.model;

import com.ems.teachmate.subscription.domain.exception.InvalidSubscriptionDataException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionRevisionConflictException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionTransitionException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

public final class Subscription {
  public record Opened(Subscription subscription, SubscriptionTransition transition) {}

  private final UUID id;
  private final UUID workspaceId;
  private final SubscriberKind kind;
  private final UUID planId;
  private SubscriptionStatus status;
  private SubscriptionTerm term;
  private Instant endedAt;
  private int revision;

  private Subscription(
      UUID id,
      UUID workspaceId,
      SubscriberKind kind,
      UUID planId,
      SubscriptionStatus status,
      SubscriptionTerm term,
      Instant endedAt,
      int revision) {
    if (id == null
        || workspaceId == null
        || kind == null
        || planId == null
        || status == null
        || term == null
        || revision < 0
        || (status.isOpen() != (endedAt == null))) {
      throw new IllegalArgumentException("Dữ liệu đăng ký dịch vụ không hợp lệ.");
    }
    this.id = id;
    this.workspaceId = workspaceId;
    this.kind = kind;
    this.planId = planId;
    this.status = status;
    this.term = term;
    this.endedAt = endedAt == null ? null : time(endedAt);
    this.revision = revision;
  }

  public static Subscription restore(
      UUID id,
      UUID workspaceId,
      SubscriberKind kind,
      UUID planId,
      SubscriptionStatus status,
      SubscriptionTerm term,
      Instant endedAt,
      int revision) {
    return new Subscription(id, workspaceId, kind, planId, status, term, endedAt, revision);
  }

  public static Opened startTrial(
      UUID id,
      UUID workspaceId,
      SubscriberKind kind,
      UUID planId,
      Instant trialEndsAt,
      String reason,
      Instant now) {
    Instant at = time(now);
    Instant end = trialEndsAt == null ? at.plus(30, ChronoUnit.DAYS) : time(trialEndsAt);
    if (end.isBefore(at.plus(1, ChronoUnit.DAYS)) || end.isAfter(at.plus(90, ChronoUnit.DAYS))) {
      throw new InvalidSubscriptionDataException(
          "trialEndsAt", "Kỳ dùng thử phải từ 1 đến 90 ngày.");
    }
    SubscriptionTransition transition =
        new SubscriptionTransition(
            SubscriptionChangeType.TRIAL_STARTED, null, SubscriptionStatus.TRIAL, reason, at);
    Subscription subscription =
        new Subscription(
            id,
            workspaceId,
            kind,
            planId,
            SubscriptionStatus.TRIAL,
            new SubscriptionTerm(at, end),
            null,
            0);
    return new Opened(subscription, transition);
  }

  public static Opened activateNew(
      UUID id,
      UUID workspaceId,
      SubscriberKind kind,
      UUID planId,
      Instant termEndsAt,
      String reason,
      Instant now) {
    Instant at = time(now);
    SubscriptionTransition transition =
        new SubscriptionTransition(
            SubscriptionChangeType.ACTIVATED, null, SubscriptionStatus.ACTIVE, reason, at);
    Subscription subscription =
        new Subscription(
            id,
            workspaceId,
            kind,
            planId,
            SubscriptionStatus.ACTIVE,
            activeTerm(at, termEndsAt, at),
            null,
            0);
    return new Opened(subscription, transition);
  }

  public SubscriptionTransition activate(
      Instant termEndsAt, int expectedRevision, String reason, Instant now) {
    requireRevision(expectedRevision);
    Instant at = time(now);
    requireSource(SubscriptionStatus.TRIAL, at);
    SubscriptionTerm next = activeTerm(at, termEndsAt, at);
    SubscriptionTransition result = change(SubscriptionChangeType.ACTIVATED, reason, at);
    term = next;
    return result;
  }

  public SubscriptionTransition renew(
      Instant termEndsAt, int expectedRevision, String reason, Instant now) {
    requireRevision(expectedRevision);
    Instant at = time(now);
    requireSource(SubscriptionStatus.ACTIVE, at);
    SubscriptionTerm next = activeTerm(term.endsAt(), termEndsAt, at);
    SubscriptionTransition result = change(SubscriptionChangeType.RENEWED, reason, at);
    term = next;
    return result;
  }

  public SubscriptionTransition pause(int expectedRevision, String reason, Instant now) {
    requireRevision(expectedRevision);
    Instant at = time(now);
    requireSource(SubscriptionStatus.ACTIVE, at);
    return change(SubscriptionChangeType.PAUSED, reason, at);
  }

  public SubscriptionTransition resume(int expectedRevision, String reason, Instant now) {
    requireRevision(expectedRevision);
    Instant at = time(now);
    requireSource(SubscriptionStatus.PAUSED, at);
    return change(SubscriptionChangeType.RESUMED, reason, at);
  }

  public SubscriptionTransition cancel(int expectedRevision, String reason, Instant now) {
    requireRevision(expectedRevision);
    Instant at = time(now);
    if (!effectiveStatusAt(at).isOpen()) {
      throw new SubscriptionTransitionException();
    }
    return change(SubscriptionChangeType.CANCELLED, reason, at);
  }

  public SubscriptionTransition expire(int expectedRevision, String reason, Instant now) {
    requireRevision(expectedRevision);
    Instant at = time(now);
    if (!status.isOpen() || !term.hasEndedAt(at)) {
      throw new SubscriptionTransitionException();
    }
    return change(SubscriptionChangeType.EXPIRED, reason, at);
  }

  private void requireSource(SubscriptionStatus source, Instant at) {
    if (effectiveStatusAt(at) != source) {
      throw new SubscriptionTransitionException();
    }
  }

  private void requireRevision(int expectedRevision) {
    if (expectedRevision != revision) {
      throw new SubscriptionRevisionConflictException();
    }
  }

  private SubscriptionTransition change(SubscriptionChangeType type, String reason, Instant at) {
    SubscriptionStatus target =
        switch (type) {
          case ACTIVATED, RENEWED, RESUMED -> SubscriptionStatus.ACTIVE;
          case PAUSED -> SubscriptionStatus.PAUSED;
          case CANCELLED -> SubscriptionStatus.CANCELLED;
          case EXPIRED -> SubscriptionStatus.EXPIRED;
          default -> throw new SubscriptionTransitionException();
        };
    SubscriptionTransition transition =
        new SubscriptionTransition(type, status, target, reason, at);
    status = target;
    endedAt = target == SubscriptionStatus.EXPIRED ? term.endsAt() : target.isOpen() ? null : at;
    revision++;
    return transition;
  }

  private static SubscriptionTerm activeTerm(Instant start, Instant end, Instant now) {
    if (end == null || !time(end).isAfter(now)) {
      throw new InvalidSubscriptionDataException(
          "termEndsAt", "Ngày kết thúc phải sau thời điểm hiện tại.");
    }
    Instant finish = time(end);
    if (finish.isAfter(now.atOffset(ZoneOffset.UTC).plusYears(3).toInstant())) {
      throw new InvalidSubscriptionDataException(
          "termEndsAt", "Kỳ đăng ký không được vượt quá 3 năm.");
    }
    if (!finish.isAfter(start)) {
      throw new InvalidSubscriptionDataException(
          "termEndsAt", "Ngày kết thúc mới phải sau ngày kết thúc cũ.");
    }
    return new SubscriptionTerm(start, finish);
  }

  private static Instant time(Instant at) {
    if (at == null) {
      throw new IllegalArgumentException("Thời điểm không được để trống.");
    }
    return at.truncatedTo(ChronoUnit.MICROS);
  }

  public SubscriptionStatus effectiveStatusAt(Instant at) {
    return status.isOpen() && term.hasEndedAt(at) ? SubscriptionStatus.EXPIRED : status;
  }

  public UUID id() {
    return id;
  }

  public UUID workspaceId() {
    return workspaceId;
  }

  public SubscriberKind kind() {
    return kind;
  }

  public UUID planId() {
    return planId;
  }

  public SubscriptionStatus status() {
    return status;
  }

  public SubscriptionTerm term() {
    return term;
  }

  public Instant endedAt() {
    return endedAt;
  }

  public int revision() {
    return revision;
  }
}
