package com.ems.teachmate.subscription.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.subscription.application.port.out.ActiveStudentSnapshotStore;
import com.ems.teachmate.subscription.application.query.ActiveStudentMonthSummary;
import com.ems.teachmate.subscription.domain.model.ActiveStudentSnapshot;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.entity.ActiveStudentSnapshotEntity;
import com.ems.teachmate.subscription.infrastructure.persistence.jpa.repository.JpaActiveStudentSnapshotRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class JpaActiveStudentSnapshotStore implements ActiveStudentSnapshotStore {
  private final JpaActiveStudentSnapshotRepository snapshots;
  private final JdbcTemplate jdbc;

  public JpaActiveStudentSnapshotStore(
      JpaActiveStudentSnapshotRepository snapshots, JdbcTemplate jdbc) {
    this.snapshots = snapshots;
    this.jdbc = jdbc;
  }

  @Override
  @Transactional
  public boolean insertIfAbsent(ActiveStudentSnapshot snapshot) {
    int inserted =
        jdbc.update(
            """
        INSERT INTO subscription.active_student_snapshots
          (id, workspace_id, cycle_month, revision, rule_version, student_count, computed_at, reason, created_by)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT ON CONSTRAINT active_student_snapshots_unique DO NOTHING
        """,
            snapshot.id(),
            snapshot.workspaceId(),
            snapshot.cycle().atDay(1),
            snapshot.revision(),
            snapshot.ruleVersion(),
            snapshot.studentCount(),
            snapshot.computedAt().atOffset(ZoneOffset.UTC),
            snapshot.reason(),
            snapshot.createdBy());
    if (inserted == 0) return false;

    if (!snapshot.students().isEmpty()) {
      jdbc.batchUpdate(
          "INSERT INTO subscription.active_student_snapshot_members (snapshot_id, student_id) VALUES (?, ?)",
          snapshot.students().stream()
              .map(student -> new Object[] {snapshot.id(), student})
              .toList());
    }
    return true;
  }

  @Override
  public Optional<ActiveStudentSnapshot> findLatest(UUID workspaceId, YearMonth cycle) {
    return snapshots
        .findFirstByWorkspaceIdAndCycleMonthOrderByRevisionDesc(workspaceId, cycle.atDay(1))
        .map(this::restore);
  }

  private ActiveStudentSnapshot restore(ActiveStudentSnapshotEntity row) {
    Set<UUID> students =
        Set.copyOf(
            jdbc.queryForList(
                "SELECT student_id FROM subscription.active_student_snapshot_members WHERE snapshot_id = ?",
                UUID.class,
                row.getId()));
    return new ActiveStudentSnapshot(
        row.getId(),
        row.getWorkspaceId(),
        YearMonth.from(row.getCycleMonth()),
        row.getRevision(),
        row.getRuleVersion(),
        students,
        row.getComputedAt(),
        row.getReason(),
        row.getCreatedBy());
  }

  @Override
  public List<ActiveStudentMonthSummary> findLatestSummaries(
      UUID workspaceId, YearMonth from, YearMonth to) {
    return jdbc.query(
        """
        SELECT DISTINCT ON (cycle_month) cycle_month, revision, rule_version, student_count, computed_at
        FROM subscription.active_student_snapshots
        WHERE workspace_id = ? AND cycle_month BETWEEN ? AND ?
        ORDER BY cycle_month, revision DESC
        """,
        (row, ignored) ->
            new ActiveStudentMonthSummary(
                YearMonth.from(row.getObject("cycle_month", LocalDate.class)),
                row.getInt("revision"),
                row.getInt("rule_version"),
                row.getInt("student_count"),
                row.getObject("computed_at", OffsetDateTime.class).toInstant()),
        workspaceId,
        from.atDay(1),
        to.atDay(1));
  }
}
