package com.ems.teachmate.subscription.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.audit.domain.model.AuditAction;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.domain.model.AuditTarget;
import com.ems.teachmate.audit.infrastructure.persistence.jpa.mapper.AuditEntryPersistenceMapper;
import com.ems.teachmate.audit.infrastructure.persistence.jpa.repository.JpaAuditEntryRepository;
import com.ems.teachmate.subscription.application.command.StartSubscriptionCommand;
import com.ems.teachmate.subscription.application.command.StartSubscriptionCommand.Action;
import com.ems.teachmate.subscription.application.command.TransitionSubscriptionCommand;
import com.ems.teachmate.subscription.application.command.TransitionSubscriptionCommand.Type;
import com.ems.teachmate.subscription.application.port.in.SubscriptionAdministrationUseCase;
import com.ems.teachmate.subscription.application.port.out.SubscriptionStore;
import com.ems.teachmate.subscription.application.query.SubscriptionChangeView;
import com.ems.teachmate.subscription.application.query.SubscriptionDetailView;
import com.ems.teachmate.subscription.domain.exception.InvoiceNotFoundException;
import com.ems.teachmate.subscription.domain.exception.PlanAudienceMismatchException;
import com.ems.teachmate.subscription.domain.exception.PlanNotFoundException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionAlreadyOpenException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionNotApplicableException;
import com.ems.teachmate.subscription.domain.exception.SubscriptionRevisionConflictException;
import com.ems.teachmate.subscription.domain.model.InvoiceStatus;
import com.ems.teachmate.subscription.domain.model.PlanCode;
import com.ems.teachmate.subscription.domain.model.SubscriberKind;
import com.ems.teachmate.subscription.domain.model.Subscription;
import com.ems.teachmate.subscription.domain.model.SubscriptionChangeType;
import com.ems.teachmate.subscription.domain.model.SubscriptionStatus;
import com.ems.teachmate.subscription.domain.model.SubscriptionTerm;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import({
  TestcontainersConfiguration.class,
  SubscriptionAdministrationServiceTests.TimeConfiguration.class
})
@ActiveProfiles("test")
@SpringBootTest
class SubscriptionAdministrationServiceTests {
  private static final Instant RAW = Instant.parse("2026-11-21T00:00:00.123456789Z");
  private static final Instant NOW = RAW.truncatedTo(ChronoUnit.MICROS);
  private static final UUID ACTOR = UUID.randomUUID();
  private static final PlanCode PLAN = new PlanCode("CENTER_STANDARD");
  @Autowired SubscriptionAdministrationUseCase service;
  @Autowired SubscriptionStore store;
  @Autowired JdbcTemplate jdbc;
  @Autowired JpaAuditEntryRepository trail;
  @Autowired AuditEntryPersistenceMapper auditMapper;
  @Autowired tools.jackson.databind.ObjectMapper auditJson;

  @TestConfiguration(proxyBeanMethods = false)
  static class TimeConfiguration {
    @Bean
    @Primary
    Clock subscriptionClock() {
      return Clock.fixed(RAW, ZoneOffset.UTC);
    }
  }

  @BeforeEach
  void actor() {
    jdbc.update(
        "INSERT INTO identity.accounts (id, email, status, display_name) VALUES (?, ?, 'DISABLED', 'Kiểm thử L5') ON CONFLICT (id) DO NOTHING",
        ACTOR,
        "test-" + ACTOR + "@teachmate.invalid");
  }

  @Test
  void eachCommandAuditsOnceAndOnlyPaymentMarksPaid() {
    SubscriptionDetailView value = start(workspace("ORGANIZATION"), Action.TRIAL);
    check(value, 1);
    assertThat(value.invoices()).isEmpty();
    assertThat(value.changes().getFirst().previousValue()).isNull();
    value = move(value, Type.ACTIVATE, NOW.plusSeconds(86400));
    check(value, 2);
    assertThat(value.invoices()).hasSize(1);
    value = move(value, Type.RENEW, NOW.plusSeconds(172800));
    check(value, 3);
    assertThat(value.subscription().term().startsAt()).isEqualTo(NOW.plusSeconds(86400));
    int audits = 3;
    for (Type type : List.of(Type.PAUSE, Type.RESUME, Type.CANCEL)) {
      value = move(value, type, null);
      check(value, ++audits);
      assertThat(value.invoices())
          .hasSize(2)
          .allSatisfy(i -> assertThat(i.status()).isEqualTo(InvoiceStatus.PENDING));
    }
    UUID id = value.subscription().id();
    value =
        service.recordPayment(id, value.invoices().getFirst().id(), " REF ", 125000L, " ", ACTOR);
    check(value, 7);
    SubscriptionChangeView payment = change(value, SubscriptionChangeType.PAYMENT_RECORDED);
    assertThat(payment.reason()).isEqualTo("Ghi nhận thanh toán");
    assertThat(payment.previousValue()).containsKey("invoice");
    assertThat(payment.newValue()).containsKey("invoice");
    assertThat(value.invoices())
        .filteredOn(i -> i.status() == InvoiceStatus.PAID)
        .singleElement()
        .satisfies(i -> assertThat(i.note()).isNull());
    UUID pending = value.invoices().getLast().id();
    assertThat(value.invoices().getLast().status()).isEqualTo(InvoiceStatus.PENDING);
    value = service.voidInvoice(id, pending, " Hủy hóa đơn ", ACTOR);
    check(value, 8);
    assertThat(change(value, SubscriptionChangeType.INVOICE_VOIDED).reason())
        .isEqualTo("Hủy hóa đơn");
    assertThat(value.invoices())
        .filteredOn(i -> i.status() == InvoiceStatus.VOID)
        .singleElement()
        .satisfies(i -> assertThat(i.note()).isEqualTo("Hủy hóa đơn"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"ACCOUNT", "PLATFORM", "MISSING", "PERSONAL", "ORGANIZATION"})
  void rejectsWorkspaceAudienceAndMissingPlanWithoutWrites(String type) {
    UUID workspace = type.equals("MISSING") ? UUID.randomUUID() : workspace(type);
    Class<? extends RuntimeException> error =
        type.equals("PERSONAL")
            ? PlanAudienceMismatchException.class
            : type.equals("ORGANIZATION")
                ? PlanNotFoundException.class
                : SubscriptionNotApplicableException.class;
    PlanCode code = new PlanCode(type.equals("ORGANIZATION") ? "TEST_MISSING" : "CENTER_STANDARD");
    assertThatThrownBy(
            () ->
                service.start(
                    new StartSubscriptionCommand(workspace, Action.TRIAL, code, null, "Thử"),
                    ACTOR))
        .isInstanceOf(error);
    assertThat(count("subscriptions", workspace)).isZero();
    assertThat(count("subscription_changes", workspace)).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM platform.audit_trail WHERE tenant_id=?",
                Integer.class,
                workspace))
        .isZero();
  }

  @Test
  void rejectsOpenStaleRevisionAndForeignInvoiceWithoutAudit() {
    UUID workspace = workspace("ORGANIZATION");
    SubscriptionDetailView first = start(workspace, Action.ACTIVATE);
    SubscriptionDetailView other = start(workspace("ORGANIZATION"), Action.ACTIVATE);
    UUID id = first.subscription().id();
    UUID invoice = other.invoices().getFirst().id();
    assertThatThrownBy(() -> start(workspace, Action.TRIAL))
        .isInstanceOf(SubscriptionAlreadyOpenException.class);
    assertThatThrownBy(
            () ->
                service.transition(
                    new TransitionSubscriptionCommand(id, Type.PAUSE, 99, "Thử", null), ACTOR))
        .isInstanceOf(SubscriptionRevisionConflictException.class);
    assertThatThrownBy(() -> service.recordPayment(id, invoice, "REF", null, null, ACTOR))
        .isInstanceOf(InvoiceNotFoundException.class);
    assertThatThrownBy(() -> service.voidInvoice(id, invoice, "Hủy", ACTOR))
        .isInstanceOf(InvoiceNotFoundException.class);
    check(service.detail(id), 1);
    check(service.detail(other.subscription().id()), 1);
  }

  @Test
  void expiredOpenIsAuditedWithSystemActorThenNewSubscriptionIsCreated() {
    UUID workspace = workspace("ORGANIZATION");
    Subscription old = overdue(workspace);
    SubscriptionDetailView next = start(workspace, Action.ACTIVATE);
    SubscriptionDetailView ended = service.detail(old.id());
    assertThat(ended.subscription().status()).isEqualTo(SubscriptionStatus.EXPIRED);
    assertThat(ended.subscription().endedAt()).isEqualTo(old.term().endsAt());
    assertThat(ended.changes()).hasSize(1);
    SubscriptionChangeView expiry = ended.changes().getFirst();
    assertThat(expiry.actorAccountId())
        .isEqualTo(UUID.fromString("00000000-0000-4000-8000-000000000002"));
    assertThat(expiry.reason()).isEqualTo("Hết hạn tự động");
    assertThat(expiry.changeType()).isEqualTo(SubscriptionChangeType.EXPIRED);
    check(ended, 1);
    check(next, 1);
    assertThat(count("subscription_changes", workspace)).isEqualTo(2);
    SubscriptionAdministrationUseCase.WorkspaceSubscriptions history =
        service.workspaceSubscriptions(workspace);
    assertThat(history.open().subscription().id()).isEqualTo(next.subscription().id());
    assertThat(history.history())
        .extracting(v -> v.subscription().id())
        .containsExactly(next.subscription().id(), old.id());
  }

  @Test
  void expirySkipsFutureAndTerminalWithoutDuplicateAudit() {
    SubscriptionDetailView future = start(workspace("ORGANIZATION"), Action.TRIAL);
    service.expireDue(future.subscription().id());
    check(service.detail(future.subscription().id()), 1);
    Subscription old = overdue(workspace("ORGANIZATION"));
    service.expireDue(old.id());
    service.expireDue(old.id());
    check(service.detail(old.id()), 1);
  }

  @Test
  void auditFailureRollsBackExpiryNewSubscriptionInvoiceAndAuditTogether() {
    UUID workspace = workspace("ORGANIZATION");
    Subscription old = overdue(workspace);
    jdbc.execute(
        "ALTER TABLE subscription.subscription_changes ADD CONSTRAINT test_reject_subscription_audit CHECK (workspace_id <> '"
            + workspace
            + "'::uuid OR change_type='EXPIRED') NOT VALID");
    try {
      assertThatThrownBy(() -> start(workspace, Action.ACTIVATE))
          .isInstanceOf(DataAccessException.class);
      assertThat(store.findById(old.id()).orElseThrow()).usingRecursiveComparison().isEqualTo(old);
      assertThat(count("subscriptions", workspace)).isEqualTo(1);
      assertThat(count("subscription_invoices", workspace)).isZero();
      assertThat(count("subscription_changes", workspace)).isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM platform.audit_trail WHERE tenant_id=?",
                  Integer.class,
                  workspace))
          .isZero();
    } finally {
      jdbc.execute(
          "ALTER TABLE subscription.subscription_changes DROP CONSTRAINT test_reject_subscription_audit");
    }
  }

  private SubscriptionDetailView start(UUID workspace, Action action) {
    Instant end = action == Action.TRIAL ? null : NOW.plusSeconds(86400);
    return service.start(
        new StartSubscriptionCommand(workspace, action, PLAN, end, "Khởi tạo"), ACTOR);
  }

  private SubscriptionDetailView move(SubscriptionDetailView view, Type type, Instant end) {
    return service.transition(
        new TransitionSubscriptionCommand(
            view.subscription().id(), type, view.subscription().revision(), "Chuyển", end),
        ACTOR);
  }

  private Subscription overdue(UUID workspace) {
    UUID plan =
        jdbc.queryForObject(
            "SELECT id FROM subscription.plans WHERE code='CENTER_STANDARD'", UUID.class);
    Subscription value =
        Subscription.restore(
            UUID.randomUUID(),
            workspace,
            SubscriberKind.ORGANIZATION,
            plan,
            SubscriptionStatus.ACTIVE,
            new SubscriptionTerm(NOW.minusSeconds(172800), NOW.minusSeconds(86400)),
            null,
            0);
    store.insert(value, ACTOR, NOW.minusSeconds(172800));
    return value;
  }

  private UUID workspace(String type) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Kiểm thử L5', ?)",
        id,
        type);
    return id;
  }

  private void check(SubscriptionDetailView view, int expected) {
    assertThat(view.changes()).hasSize(expected);
    UUID id = view.subscription().id();
    UUID tenant = view.subscription().workspaceId();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM platform.audit_trail WHERE target_id=?",
                Integer.class,
                id.toString()))
        .isEqualTo(expected);
    for (SubscriptionChangeView row : view.changes()) {
      UUID entryId =
          jdbc.queryForObject(
              "SELECT id FROM platform.audit_trail WHERE target_id=? AND action=?",
              UUID.class,
              id.toString(),
              row.changeType().name());
      AuditEntry entry = auditMapper.toDomain(trail.findById(entryId).orElseThrow(), auditJson);
      assertThat(entry.correlationId()).matches("sys-[0-9a-f-]{36}");
      assertThat(entry)
          .isEqualTo(
              new AuditEntry(
                  entry.id(),
                  NOW,
                  AuditSource.SUBSCRIPTION,
                  new AuditAction(row.changeType().name()),
                  row.actorAccountId(),
                  tenant,
                  AuditTarget.of("SUBSCRIPTION", id),
                  entry.correlationId(),
                  row.reason(),
                  row.previousValue(),
                  row.newValue()));
      assertThat(row.newValue()).containsKeys("status", "term", "planCode");
      assertThat(row.changedAt()).isEqualTo(NOW);
    }
    assertThat(view.planCode()).isEqualTo("CENTER_STANDARD");
    assertThat(view.planName()).isNotBlank();
    assertThat(view.effectiveStatus()).isEqualTo(view.subscription().effectiveStatusAt(NOW));
  }

  private SubscriptionChangeView change(SubscriptionDetailView view, SubscriptionChangeType type) {
    return view.changes().stream().filter(c -> c.changeType() == type).findFirst().orElseThrow();
  }

  private int count(String table, UUID workspace) {
    String predicate =
        table.equals("subscription_invoices")
            ? "subscription_id IN (SELECT id FROM subscription.subscriptions WHERE workspace_id=?)"
            : "workspace_id=?";
    return jdbc.queryForObject(
        "SELECT count(*) FROM subscription." + table + " WHERE " + predicate,
        Integer.class,
        workspace);
  }
}
