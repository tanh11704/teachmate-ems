package com.ems.teachmate.subscription.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.subscription.application.port.out.ActiveStudentSnapshotStore;
import com.ems.teachmate.subscription.application.query.ActiveStudentMonthSummary;
import com.ems.teachmate.subscription.domain.model.ActiveStudentSnapshot;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class JpaActiveStudentSnapshotStoreTests {
  private static final YearMonth MONTH = YearMonth.of(2026, 11);
  private static final Instant NOW = Instant.parse("2026-12-01T01:02:03.123456Z");
  @Autowired ActiveStudentSnapshotStore store;
  @MockitoSpyBean JdbcTemplate jdbc;

  @Test
  void roundTripsSnapshotAndAppendsOnlyDistinctRevisions() {
    UUID workspace = workspace();
    UUID student = account();
    ActiveStudentSnapshot first =
        ActiveStudentSnapshot.closedByJob(workspace, MONTH, Set.of(student), NOW);
    assertThat(store.findLatest(workspace, MONTH)).isEmpty();
    assertThat(store.insertIfAbsent(first)).isTrue();
    assertThat(store.findLatest(workspace, MONTH)).contains(first);
    assertThat(
            jdbc.queryForObject(
                "SELECT cycle_month FROM subscription.active_student_snapshots WHERE id = ?",
                LocalDate.class,
                first.id()))
        .isEqualTo(MONTH.atDay(1));

    ActiveStudentSnapshot retry =
        ActiveStudentSnapshot.closedByJob(workspace, MONTH, Set.of(account()), NOW);
    assertThat(store.insertIfAbsent(retry)).isFalse();
    assertThat(
            jdbc.queryForList(
                "SELECT student_id FROM subscription.active_student_snapshot_members WHERE snapshot_id IN (?, ?)",
                UUID.class,
                first.id(),
                retry.id()))
        .containsExactly(student);

    ActiveStudentSnapshot revised =
        new ActiveStudentSnapshot(
            UUID.randomUUID(),
            workspace,
            MONTH,
            2,
            3,
            Set.of(student, account()),
            NOW.plusNanos(1000),
            "Đối soát",
            account());
    assertThat(store.insertIfAbsent(revised)).isTrue();
    assertThat(store.findLatest(workspace, MONTH)).contains(revised);
    assertThat(store.findLatest(workspace(), MONTH)).isEmpty();
  }

  @Test
  void listsLatestSummariesInInclusiveRangeWithoutLoadingMembers() {
    UUID workspace = workspace();
    YearMonth nextMonth = MONTH.plusMonths(1);
    ActiveStudentSnapshot first =
        ActiveStudentSnapshot.closedByJob(workspace, MONTH, Set.of(), NOW);
    ActiveStudentSnapshot revised = first.revise(1, Set.of(account()), "Đối soát", account(), NOW);
    assertThat(store.insertIfAbsent(first)).isTrue();
    assertThat(store.insertIfAbsent(revised)).isTrue();
    assertThat(
            store.insertIfAbsent(
                ActiveStudentSnapshot.closedByJob(workspace, nextMonth, Set.of(), NOW)))
        .isTrue();
    assertThat(
            store.insertIfAbsent(
                ActiveStudentSnapshot.closedByJob(workspace, MONTH.minusMonths(1), Set.of(), NOW)))
        .isTrue();
    assertThat(
            store.insertIfAbsent(
                ActiveStudentSnapshot.closedByJob(
                    workspace, nextMonth.plusMonths(1), Set.of(), NOW)))
        .isTrue();
    assertThat(
            store.insertIfAbsent(
                ActiveStudentSnapshot.closedByJob(workspace(), MONTH, Set.of(), NOW)))
        .isTrue();

    clearInvocations(jdbc);
    assertThat(store.findLatestSummaries(workspace, MONTH, nextMonth))
        .containsExactly(
            new ActiveStudentMonthSummary(MONTH, 2, revised.ruleVersion(), 1, NOW),
            new ActiveStudentMonthSummary(nextMonth, 1, first.ruleVersion(), 0, NOW));
    verify(jdbc)
        .query(
            any(String.class),
            org.mockito.ArgumentMatchers.<RowMapper<ActiveStudentMonthSummary>>any(),
            eq(workspace),
            eq(MONTH.atDay(1)),
            eq(nextMonth.atDay(1)));
    verify(jdbc, never()).queryForList(any(String.class), eq(UUID.class), any(UUID.class));
  }

  @Test
  void rollsBackSnapshotWhenMemberInsertFails() {
    UUID workspace = workspace();
    ActiveStudentSnapshot invalid =
        ActiveStudentSnapshot.closedByJob(workspace, MONTH, Set.of(UUID.randomUUID()), NOW);
    assertThatThrownBy(() -> store.insertIfAbsent(invalid))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(store.findLatest(workspace, MONTH)).isEmpty();
  }

  @Test
  void rejectsUpdatesAndDeletesOnBothAuditTables() {
    ActiveStudentSnapshot first =
        ActiveStudentSnapshot.closedByJob(workspace(), MONTH, Set.of(account()), NOW);
    assertThat(store.insertIfAbsent(first)).isTrue();
    assertAppendOnly(
        "UPDATE subscription.active_student_snapshots SET student_count = 0 WHERE id = ?",
        first.id());
    assertAppendOnly("DELETE FROM subscription.active_student_snapshots WHERE id = ?", first.id());
    assertAppendOnly(
        "UPDATE subscription.active_student_snapshot_members SET student_id = student_id WHERE snapshot_id = ?",
        first.id());
    assertAppendOnly(
        "DELETE FROM subscription.active_student_snapshot_members WHERE snapshot_id = ?",
        first.id());
  }

  @Test
  void checksActorReasonPairAndRequiresActorForLaterRevisions() {
    UUID workspace = workspace();
    assertInvalidActor(workspace, 1, null, "Đối soát", "active_student_snapshots_actor_check");
    assertInvalidActor(workspace, 1, account(), null, "active_student_snapshots_actor_check");
    assertInvalidActor(workspace, 2, null, null, "active_student_snapshots_revision_actor_check");
  }

  private void assertAppendOnly(String sql, UUID id) {
    assertThatThrownBy(() -> jdbc.update(sql, id))
        .hasStackTraceContaining("Audit records are append-only");
  }

  private void assertInvalidActor(
      UUID workspace, int revision, UUID actor, String reason, String constraint) {
    assertThatThrownBy(
            () ->
                jdbc.update(
                    """
            INSERT INTO subscription.active_student_snapshots
              (id, workspace_id, cycle_month, revision, rule_version, student_count, computed_at, created_by, reason)
            VALUES (?, ?, ?, ?, 1, 0, now(), ?, ?)
            """,
                    UUID.randomUUID(),
                    workspace,
                    MONTH.atDay(1),
                    revision,
                    actor,
                    reason))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining(constraint);
  }

  private UUID workspace() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organization.workspaces(id, name, type) VALUES (?, 'Test', 'PERSONAL')", id);
    return id;
  }

  private UUID account() {
    UUID id = UUID.randomUUID();
    jdbc.update("INSERT INTO identity.accounts(id, email) VALUES (?, ?)", id, id + "@example.test");
    return id;
  }
}
