package com.ems.teachmate.subscription.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.subscription.application.port.out.SubscriptionInvoiceStore;
import com.ems.teachmate.subscription.application.port.out.SubscriptionStore;
import com.ems.teachmate.subscription.domain.exception.InvoiceTransitionException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionAlreadyOpenException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionRevisionConflictException;
import com.ems.teachmate.subscription.domain.model.InvoiceStatus;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import com.ems.teachmate.subscription.domain.model.Subscription;
import com.ems.teachmate.subscription.domain.model.SubscriptionInvoice;
import com.ems.teachmate.subscription.domain.model.SubscriptionStatus;
import com.ems.teachmate.subscription.domain.model.SubscriptionTerm;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class JpaSubscriptionStoreTests {
  private static final UUID ACTOR = UUID.fromString("00000000-0000-4000-8000-000000000002");
  private static final Instant RAW = Instant.parse("2026-11-21T00:00:00.123456789Z");
  private static final Instant NOW = RAW.truncatedTo(ChronoUnit.MICROS);
  @Autowired SubscriptionStore store;
  @Autowired SubscriptionInvoiceStore invoices;
  @Autowired JdbcTemplate jdbc;
  @Autowired PlatformTransactionManager transactions;

  @Test
  void roundTripsAllFieldsAndUpdatesRevisionWithoutChangingCreationMetadata() {
    Subscription value =
        subscription(workspace(), SubscriptionStatus.TRIAL, NOW.plusSeconds(86400));
    store.insert(value, ACTOR, RAW);
    same(value);
    assertThat(store.findOpenByWorkspace(value.workspaceId()).orElseThrow().id())
        .isEqualTo(value.id());
    assertThat(store.findById(UUID.randomUUID())).isEmpty();
    Instant changed = RAW.plusSeconds(1);
    value.activate(NOW.plusSeconds(172800), 0, "Kích hoạt", changed);
    write(() -> store.update(value, 0, changed));
    same(value);
    value.cancel(1, "Hủy", changed.plusSeconds(1));
    write(() -> store.update(value, 1, changed.plusSeconds(1)));
    same(value);
    assertThatThrownBy(() -> write(() -> store.update(value, 1, changed.plusSeconds(2))))
        .isInstanceOf(SubscriptionRevisionConflictException.class);
    same(value);
    assertThat(
            jdbc.queryForMap(
                "SELECT created_by, created_at, updated_at FROM subscription.subscriptions WHERE id=?",
                value.id()))
        .containsEntry("created_by", ACTOR);
    assertThat(time("subscriptions", "created_at", value.id())).isEqualTo(NOW);
    assertThat(time("subscriptions", "updated_at", value.id())).isEqualTo(NOW.plusSeconds(2));
    assertThat(store.findOpenByWorkspace(value.workspaceId())).isEmpty();
  }

  @Test
  void translatesOnlyOpenUniquenessAndListsHistoryNewestFirst() {
    UUID workspace = workspace();
    Subscription first = subscription(workspace, SubscriptionStatus.ACTIVE, NOW.plusSeconds(86400));
    store.insert(first, ACTOR, RAW);
    Subscription next = subscription(workspace, SubscriptionStatus.ACTIVE, NOW.plusSeconds(172800));
    assertThatThrownBy(() -> store.insert(next, ACTOR, RAW))
        .isInstanceOf(SubscriptionAlreadyOpenException.class);
    assertThatThrownBy(() -> store.insert(first, ACTOR, RAW))
        .isInstanceOf(DataIntegrityViolationException.class);
    first.cancel(0, "Hủy", NOW);
    write(() -> store.update(first, 0, NOW));
    store.insert(next, ACTOR, RAW.plusSeconds(1));
    assertThat(store.findByWorkspace(workspace))
        .extracting(Subscription::id)
        .containsExactly(next.id(), first.id());
    assertThat(store.findByWorkspace(UUID.randomUUID())).isEmpty();
  }

  @Test
  void expiryQueryFiltersStatesOrdersBoundsAndLimits() {
    Instant base = Instant.parse("1850-01-01T00:00:00.123456Z");
    List<UUID> open = new ArrayList<>();
    for (SubscriptionStatus status : SubscriptionStatus.values()) {
      Instant end = status.isOpen() ? base.plusSeconds(open.size()) : base.minusSeconds(1);
      Subscription value = subscription(workspace(), status, end);
      store.insert(value, ACTOR, RAW);
      if (status.isOpen()) {
        open.add(value.id());
      }
    }
    store.insert(
        subscription(workspace(), SubscriptionStatus.ACTIVE, base.plusSeconds(3)), ACTOR, RAW);
    assertThat(store.findOpenEndedBefore(base.plusSeconds(2), 100)).containsExactlyElementsOf(open);
    assertThat(store.findOpenEndedBefore(base.plusSeconds(2), 2))
        .containsExactlyElementsOf(open.subList(0, 2));
    assertThat(store.findOpenEndedBefore(base.plusSeconds(2).minusNanos(1), 100))
        .containsExactlyElementsOf(open.subList(0, 2));
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {" ", " Ghi chú "})
  void invoiceRoundTripNormalizesNotesAndUpdatesOnlyPending(String note) {
    Subscription subscription =
        subscription(workspace(), SubscriptionStatus.ACTIVE, NOW.plusSeconds(86400));
    store.insert(subscription, ACTOR, RAW);
    SubscriptionInvoice pending =
        new SubscriptionInvoice(
            UUID.randomUUID(),
            subscription.id(),
            subscription.term(),
            InvoiceStatus.PENDING,
            null,
            null,
            note,
            null,
            null);
    invoices.insert(pending, RAW);
    SubscriptionInvoice loaded = invoices.findById(pending.id()).orElseThrow();
    assertThat(loaded.note()).isEqualTo(note == null || note.isBlank() ? null : note.trim());
    assertThat(loaded).usingRecursiveComparison().ignoringFields("note").isEqualTo(pending);
    assertThat(invoices.findById(UUID.randomUUID())).isEmpty();
    SubscriptionInvoice paid =
        pending.recordPayment(" TEST_REF ", 125000L, " Đã trả ", ACTOR, RAW.plusSeconds(1));
    write(() -> invoices.update(paid));
    assertThat(invoices.findById(paid.id())).contains(paid);
    assertThat(invoices.findBySubscription(subscription.id())).containsExactly(paid);
    assertThat(time("subscription_invoices", "created_at", paid.id())).isEqualTo(NOW);
    assertThatThrownBy(() -> write(() -> invoices.update(paid)))
        .isInstanceOf(InvoiceTransitionException.class);
    assertThat(invoices.findById(paid.id())).contains(paid);
  }

  private Subscription subscription(UUID workspace, SubscriptionStatus status, Instant end) {
    UUID plan =
        jdbc.queryForObject(
            "SELECT id FROM subscription.plans WHERE code='CENTER_STANDARD'", UUID.class);
    return Subscription.restore(
        UUID.randomUUID(),
        workspace,
        SubscriberKind.ORGANIZATION,
        plan,
        status,
        new SubscriptionTerm(end.minusSeconds(86400), end),
        status.isOpen() ? null : end,
        0);
  }

  private UUID workspace() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Kiểm thử L3', 'ORGANIZATION')",
        id);
    return id;
  }

  private void same(Subscription expected) {
    assertThat(store.findById(expected.id()).orElseThrow())
        .usingRecursiveComparison()
        .isEqualTo(expected);
  }

  private Instant time(String table, String column, UUID id) {
    return jdbc.queryForObject(
            "SELECT " + column + " FROM subscription." + table + " WHERE id=?",
            OffsetDateTime.class,
            id)
        .toInstant();
  }

  private void write(Runnable action) {
    new TransactionTemplate(transactions).executeWithoutResult(status -> action.run());
  }
}
