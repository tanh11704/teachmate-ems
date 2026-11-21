package com.ems.teachmate.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.subscription.domain.model.SubscriptionChangeType;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class SubscriptionLifecycleSchemaTests {
  @Autowired JdbcTemplate jdbc;
  private static final String ACTOR = "00000000-0000-4000-8000-000000000002";

  @ParameterizedTest
  @ValueSource(strings = {"TRIAL", "ACTIVE", "PAUSED"})
  void enforcesOneOpenAndAllowsNewAfterCancellation(String status) {
    UUID workspace = workspace();
    UUID id = subscription(workspace, status);
    rejected(
        "23505",
        "INSERT INTO subscription.subscriptions SELECT ?, workspace_id, subscriber_kind, plan_id, status, term_starts_at, term_ends_at, ended_at, revision, created_by, created_at, updated_at FROM subscription.subscriptions WHERE id=?",
        UUID.randomUUID(),
        id);
    rejected("P0001", "DELETE FROM subscription.subscriptions WHERE id=?", id);
    rejected("23514", "UPDATE subscription.subscriptions SET ended_at=now() WHERE id=?", id);
    rejected("23514", "UPDATE subscription.subscriptions SET status='CANCELLED' WHERE id=?", id);
    assertThat(
            jdbc.update(
                "UPDATE subscription.subscriptions SET status='CANCELLED', ended_at=now() WHERE id=?",
                id))
        .isEqualTo(1);
    assertThat(subscription(workspace, "ACTIVE")).isNotEqualTo(id);
  }

  @ParameterizedTest
  @ValueSource(strings = {"CANCELLED", "EXPIRED"})
  void terminalSubscriptionsAreImmutable(String status) {
    UUID id = subscription(workspace(), status);
    rejected("P0001", "UPDATE subscription.subscriptions SET revision=revision+1 WHERE id=?", id);
    rejected("P0001", "DELETE FROM subscription.subscriptions WHERE id=?", id);
  }

  @Test
  void protectsTermRevisionAndWorkspaceReference() {
    UUID workspace = workspace();
    UUID id = subscription(workspace, "ACTIVE");
    rejected(
        "23514",
        "UPDATE subscription.subscriptions SET term_ends_at=term_starts_at WHERE id=?",
        id);
    rejected("23514", "UPDATE subscription.subscriptions SET revision=-1 WHERE id=?", id);
    rejected(
        "23503",
        "UPDATE subscription.subscriptions SET workspace_id=? WHERE id=?",
        UUID.randomUUID(),
        id);
    rejected(
        "23503",
        "UPDATE subscription.subscriptions SET plan_id=? WHERE id=?",
        UUID.randomUUID(),
        id);
    rejected("23503", "DELETE FROM organization.workspaces WHERE id=?", workspace);
  }

  @ParameterizedTest
  @ValueSource(strings = {"PAID", "VOID"})
  void settledInvoicesAreImmutableAndPendingCanBeSettled(String status) {
    UUID subscription = subscription(workspace(), "ACTIVE");
    UUID invoice = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO subscription.subscription_invoices (id, subscription_id, period_starts_at, period_ends_at, status, created_at) VALUES (?, ?, now(), now()+interval '1 day', 'PENDING', now())",
        invoice,
        subscription);
    rejected(
        "23514", "UPDATE subscription.subscription_invoices SET amount_vnd=-1 WHERE id=?", invoice);
    rejected(
        "23514",
        "UPDATE subscription.subscription_invoices SET status='PAID', recorded_at=now() WHERE id=?",
        invoice);
    rejected(
        "23514",
        "UPDATE subscription.subscription_invoices SET status='PAID', payment_reference=' ', recorded_at=now() WHERE id=?",
        invoice);
    rejected(
        "23505",
        "INSERT INTO subscription.subscription_invoices SELECT ?, subscription_id, period_starts_at, period_ends_at, status, amount_vnd, payment_reference, note, recorded_by, recorded_at, created_at FROM subscription.subscription_invoices WHERE id=?",
        UUID.randomUUID(),
        invoice);
    rejected("P0001", "DELETE FROM subscription.subscription_invoices WHERE id=?", invoice);
    rejected(
        "23514",
        "UPDATE subscription.subscription_invoices SET recorded_by=?::uuid WHERE id=?",
        ACTOR,
        invoice);
    rejected(
        "23514",
        "UPDATE subscription.subscription_invoices SET status='PAID', payment_reference='TEST_REF', recorded_at=now() WHERE id=?",
        invoice);
    rejected(
        "23514",
        "UPDATE subscription.subscription_invoices SET status='VOID', recorded_by=?::uuid, recorded_at=now() WHERE id=?",
        ACTOR,
        invoice);
    assertThat(
            jdbc.update(
                "UPDATE subscription.subscription_invoices SET status=?, payment_reference=?, note='Kiểm thử', recorded_by=?::uuid, recorded_at=now() WHERE id=?",
                status,
                status.equals("PAID") ? "TEST_REF" : null,
                ACTOR,
                invoice))
        .isEqualTo(1);
    rejected(
        "P0001", "UPDATE subscription.subscription_invoices SET note='Sửa' WHERE id=?", invoice);
    rejected("P0001", "DELETE FROM subscription.subscription_invoices WHERE id=?", invoice);
  }

  @ParameterizedTest
  @EnumSource(SubscriptionChangeType.class)
  void acceptsNineAuditTypesAndRejectsMutation(SubscriptionChangeType type) {
    UUID workspace = workspace();
    UUID subscription = subscription(workspace, "ACTIVE");
    UUID audit = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO subscription.subscription_changes (id, subscription_id, workspace_id, actor_account_id, change_type, to_status, reason, new_value, changed_at) VALUES (?, ?, ?, ?::uuid, ?, 'ACTIVE', 'Kiểm thử', '{}'::jsonb, now())",
        audit,
        subscription,
        workspace,
        ACTOR,
        type.name());
    rejected(
        "P0001", "UPDATE subscription.subscription_changes SET reason='Sửa' WHERE id=?", audit);
    rejected("P0001", "DELETE FROM subscription.subscription_changes WHERE id=?", audit);
    rejected(
        "23514",
        "INSERT INTO subscription.subscription_changes SELECT ?, subscription_id, workspace_id, actor_account_id, 'PLAN_CHANGED', from_status, to_status, reason, previous_value, new_value, changed_at FROM subscription.subscription_changes WHERE id=?",
        UUID.randomUUID(),
        audit);
  }

  private UUID workspace() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type, created_at) VALUES (?, 'Kiểm thử L2', 'ORGANIZATION', now())",
        id);
    return id;
  }

  private UUID subscription(UUID workspace, String status) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO subscription.subscriptions (id, workspace_id, subscriber_kind, plan_id, status, term_starts_at, term_ends_at, ended_at, created_by, created_at, updated_at) SELECT ?, ?, 'ORGANIZATION', id, ?, now(), now()+interval '1 day', CASE WHEN ? IN ('CANCELLED','EXPIRED') THEN now() END, ?::uuid, now(), now() FROM subscription.plans WHERE code='CENTER_STANDARD'",
        id,
        workspace,
        status,
        status,
        ACTOR);
    return id;
  }

  private void rejected(String state, String sql, Object... args) {
    assertThatThrownBy(() -> jdbc.update(sql, args))
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .isInstanceOf(PSQLException.class)
        .extracting("SQLState")
        .isEqualTo(state);
  }
}
