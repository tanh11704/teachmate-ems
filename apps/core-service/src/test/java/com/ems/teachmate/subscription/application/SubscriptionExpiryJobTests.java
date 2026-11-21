package com.ems.teachmate.subscription.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.subscription.application.port.in.SubscriptionAdministrationUseCase;
import com.ems.teachmate.subscription.application.port.out.SubscriptionChangeLog;
import com.ems.teachmate.subscription.application.port.out.SubscriptionStore;
import com.ems.teachmate.subscription.domain.exception.SubscriptionRevisionConflictException;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import com.ems.teachmate.subscription.domain.model.Subscription;
import com.ems.teachmate.subscription.domain.model.SubscriptionStatus;
import com.ems.teachmate.subscription.domain.model.SubscriptionTerm;
import com.ems.teachmate.subscription.infrastructure.jobs.SubscriptionExpiryJob;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class SubscriptionExpiryJobTests {
  private static final UUID SYSTEM = UUID.fromString("00000000-0000-4000-8000-000000000002");
  @Autowired SubscriptionStore store;
  @Autowired SubscriptionAdministrationUseCase service;
  @Autowired SubscriptionChangeLog changes;
  @Autowired JdbcTemplate jdbc;
  @Autowired Clock clock;
  @Autowired ApplicationContext context;

  @Test
  void manualSweepExpiresOnlyDueSubscriptionsAndAuditsSystemActor() {
    assertThat(context.getBeansOfType(SubscriptionExpiryJob.class)).isEmpty();
    Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    Subscription past = subscription(now.minusSeconds(1));
    Subscription future = subscription(now.plusSeconds(86400));
    new SubscriptionExpiryJob(store, service, clock).sweep();
    Subscription expired = store.findById(past.id()).orElseThrow();
    assertThat(expired.status()).isEqualTo(SubscriptionStatus.EXPIRED);
    assertThat(expired.endedAt()).isEqualTo(past.term().endsAt());
    assertThat(changes.findBySubscription(past.id()))
        .singleElement()
        .satisfies(
            c -> {
              assertThat(c.actorAccountId()).isEqualTo(SYSTEM);
              assertThat(c.toStatus()).isEqualTo(SubscriptionStatus.EXPIRED);
              assertThat(c.reason()).isEqualTo("Hết hạn tự động");
            });
    assertThat(store.findById(future.id()).orElseThrow())
        .usingRecursiveComparison()
        .isEqualTo(future);
    assertThat(changes.findBySubscription(future.id())).isEmpty();
  }

  @Test
  void conflictsAndOtherFailuresDoNotBlockFollowingIds() {
    SubscriptionStore candidates = mock(SubscriptionStore.class);
    SubscriptionAdministrationUseCase failing = mock(SubscriptionAdministrationUseCase.class);
    Instant raw = Instant.parse("2026-11-21T00:00:00.123456789Z");
    Instant at = raw.truncatedTo(ChronoUnit.MICROS);
    UUID conflict = UUID.randomUUID();
    UUID error = UUID.randomUUID();
    UUID good = UUID.randomUUID();
    when(candidates.findOpenEndedBefore(at, 100)).thenReturn(List.of(conflict, error, good));
    doThrow(new SubscriptionRevisionConflictException()).when(failing).expireDue(conflict);
    doThrow(new IllegalStateException("Kiểm thử lỗi độc lập")).when(failing).expireDue(error);
    SubscriptionExpiryJob job =
        new SubscriptionExpiryJob(candidates, failing, Clock.fixed(raw, ZoneOffset.UTC));
    assertThatCode(job::sweep).doesNotThrowAnyException();
    verify(candidates).findOpenEndedBefore(at, 100);
    verify(failing).expireDue(good);
  }

  private Subscription subscription(Instant end) {
    UUID workspace = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Kiểm thử job', 'ORGANIZATION')",
        workspace);
    UUID plan =
        jdbc.queryForObject(
            "SELECT id FROM subscription.plans WHERE code='CENTER_STANDARD'", UUID.class);
    Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    Subscription value =
        Subscription.restore(
            UUID.randomUUID(),
            workspace,
            SubscriberKind.ORGANIZATION,
            plan,
            SubscriptionStatus.ACTIVE,
            new SubscriptionTerm(now.minusSeconds(86400), end),
            null,
            0);
    store.insert(value, SYSTEM, now);
    return value;
  }
}
