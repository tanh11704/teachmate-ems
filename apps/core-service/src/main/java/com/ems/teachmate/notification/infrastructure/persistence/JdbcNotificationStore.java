package com.ems.teachmate.notification.infrastructure.persistence;

import com.ems.teachmate.notification.application.port.out.NotificationStore;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.domain.Notice.DeliveryStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JdbcNotificationStore implements NotificationStore {
  private final JdbcTemplate jdbc;

  public boolean emailOptIn(UUID accountId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select coalesce((select email_opt_in from notification.assignment_email_preferences where account_id = ?), false)",
            Boolean.class,
            accountId));
  }

  public boolean emailOptInFor(UUID accountId, Instant assignedAt) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select exists(select 1 from notification.assignment_email_preferences where account_id = ? and email_opt_in and updated_at <= ?)",
            Boolean.class,
            accountId,
            Timestamp.from(assignedAt)));
  }

  public void setEmailOptIn(UUID accountId, boolean enabled, Instant now) {
    jdbc.update(
        "insert into notification.assignment_email_preferences as p(account_id, email_opt_in, updated_at) values (?, ?, ?) on conflict(account_id) do update set email_opt_in = excluded.email_opt_in, updated_at = case when p.email_opt_in = excluded.email_opt_in then p.updated_at else excluded.updated_at end",
        accountId,
        enabled,
        Timestamp.from(now));
    if (!enabled)
      jdbc.update(
          "update notification.notices set email_status = 'SKIPPED' where recipient_id = ? and email_status = 'PENDING'",
          accountId);
  }

  public void insert(Notice n) {
    jdbc.update(
        "insert into notification.notices(id,event_id,workspace_id,recipient_id,assignment_id,created_at,email_status,next_attempt_at) values (?,?,?,?,?,?,?,?) on conflict(workspace_id,event_id,recipient_id) do nothing",
        n.id(),
        n.eventId(),
        n.workspaceId(),
        n.recipientId(),
        n.assignmentId(),
        Timestamp.from(n.createdAt()),
        n.emailStatus().name(),
        Timestamp.from(n.createdAt()));
  }

  public List<Notice> inbox(UUID accountId, int page, int size) {
    return jdbc.query(
        "select * from notification.notices where recipient_id = ? order by created_at desc, id desc limit ? offset ?",
        this::row,
        accountId,
        size + 1,
        (long) page * size);
  }

  public Optional<Notice> find(UUID accountId, UUID id) {
    return jdbc
        .query(
            "select * from notification.notices where recipient_id = ? and id = ?",
            this::row,
            accountId,
            id)
        .stream()
        .findFirst();
  }

  public void markRead(UUID accountId, UUID id, Instant now) {
    jdbc.update(
        "update notification.notices set read_at = coalesce(read_at, ?) where recipient_id = ? and id = ?",
        Timestamp.from(now),
        accountId,
        id);
  }

  public List<Notice> lockPending(Instant now, int size) {
    return jdbc.query(
        "select * from notification.notices where email_status = 'PENDING' and next_attempt_at <= ? order by next_attempt_at, id limit ? for update skip locked",
        this::row,
        Timestamp.from(now),
        size);
  }

  public void delivery(Notice n, DeliveryStatus status, int attempts, Instant next) {
    jdbc.update(
        "update notification.notices set email_status = ?, attempts = ?, next_attempt_at = ? where workspace_id = ? and recipient_id = ? and id = ?",
        status.name(),
        attempts,
        Timestamp.from(next),
        n.workspaceId(),
        n.recipientId(),
        n.id());
  }

  private Notice row(ResultSet rs, int index) throws SQLException {
    Timestamp read = rs.getTimestamp("read_at");
    return new Notice(
        rs.getObject("id", UUID.class),
        rs.getObject("event_id", UUID.class),
        rs.getObject("workspace_id", UUID.class),
        rs.getObject("recipient_id", UUID.class),
        rs.getObject("assignment_id", UUID.class),
        rs.getTimestamp("created_at").toInstant(),
        read == null ? null : read.toInstant(),
        DeliveryStatus.valueOf(rs.getString("email_status")),
        rs.getInt("attempts"));
  }
}
