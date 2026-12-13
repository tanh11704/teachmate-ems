package com.ems.teachmate.notification.infrastructure.persistence;

import com.ems.teachmate.notification.application.port.out.NotificationStore;
import com.ems.teachmate.notification.domain.ModerationLockEmail;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.domain.Notice.DeliveryStatus;
import com.ems.teachmate.notification.domain.NotificationPreference;
import com.ems.teachmate.notification.domain.NotificationType;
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

  public List<NotificationPreference> preferences(UUID accountId) {
    return jdbc.query(
        "select t.type, coalesce(p.in_app, true), coalesce(p.email, false) from (values ('ASSIGNMENT'),('RESULT'),('RISK'),('REPORT')) t(type) left join notification.preferences p on p.type=t.type and p.account_id=? order by t.type",
        (rs, i) ->
            new NotificationPreference(
                NotificationType.valueOf(rs.getString(1)), rs.getBoolean(2), rs.getBoolean(3)),
        accountId);
  }

  public void setPreference(UUID accountId, NotificationPreference preference, Instant now) {
    jdbc.update(
        "insert into notification.preferences as p(account_id,type,in_app,email,email_since) values (?,?,?,?,?) on conflict(account_id,type) do update set in_app=excluded.in_app, email=excluded.email, email_since=case when p.email=excluded.email then p.email_since else excluded.email_since end",
        accountId,
        preference.type().name(),
        preference.inApp(),
        preference.email(),
        Timestamp.from(now));
    if (preference.type() == NotificationType.ASSIGNMENT && !preference.email())
      jdbc.update(
          "update notification.notices set email_status='SKIPPED' where recipient_id=? and email_status='PENDING'",
          accountId);
  }

  public boolean emailOptIn(UUID accountId) {
    return preferences(accountId).stream()
        .filter(p -> p.type() == NotificationType.ASSIGNMENT)
        .findFirst()
        .orElseThrow()
        .email();
  }

  public boolean emailOptInFor(UUID accountId, Instant assignedAt) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select exists(select 1 from notification.preferences where account_id=? and type='ASSIGNMENT' and email and email_since <= ?)",
            Boolean.class,
            accountId,
            Timestamp.from(assignedAt)));
  }

  public void setEmailOptIn(UUID accountId, boolean enabled, Instant now) {
    jdbc.update(
        "insert into notification.preferences as p(account_id,type,in_app,email,email_since) values (?,'ASSIGNMENT',true,?,?) on conflict(account_id,type) do update set email=excluded.email, email_since=case when p.email=excluded.email then p.email_since else excluded.email_since end",
        accountId,
        enabled,
        Timestamp.from(now));
    if (!enabled)
      jdbc.update(
          "update notification.notices set email_status='SKIPPED' where recipient_id=? and email_status='PENDING'",
          accountId);
  }

  public void insert(Notice n) {
    if (n.kind() == NotificationType.MODERATION) {
      jdbc.update(
          """
          INSERT INTO notification.notices
            (id,event_id,workspace_id,recipient_id,created_at,email_status,next_attempt_at,kind,title,body)
          VALUES (?,?,?,?,?,'SKIPPED',?,'MODERATION',?,?)
          ON CONFLICT(workspace_id,event_id,recipient_id) DO NOTHING
          """,
          n.id(),
          n.eventId(),
          n.workspaceId(),
          n.recipientId(),
          Timestamp.from(n.createdAt()),
          Timestamp.from(n.createdAt()),
          n.title(),
          n.body());
      return;
    }
    if (n.kind() == NotificationType.RESULT) {
      jdbc.update(
          """
          INSERT INTO notification.notices
            (id,event_id,workspace_id,recipient_id,assignment_id,created_at,email_status,
             next_attempt_at,kind,title,body,in_app_visible)
          VALUES (?,?,?,?,?,?,'SKIPPED',?,'RESULT',?,?,
              COALESCE((SELECT in_app FROM notification.preferences WHERE account_id = ? AND type = 'RESULT'), true))
          ON CONFLICT (workspace_id,event_id,recipient_id) DO NOTHING
          """,
          n.id(),
          n.eventId(),
          n.workspaceId(),
          n.recipientId(),
          n.assignmentId(),
          Timestamp.from(n.createdAt()),
          Timestamp.from(n.createdAt()),
          n.title(),
          n.body(),
          n.recipientId());
      return;
    }
    jdbc.update(
        "insert into notification.notices(id,event_id,workspace_id,recipient_id,assignment_id,created_at,email_status,next_attempt_at,in_app_visible) values (?,?,?,?,?,?,?,?,coalesce((select in_app from notification.preferences where account_id=? and type='ASSIGNMENT'),true)) on conflict(workspace_id,event_id,recipient_id) do nothing",
        n.id(),
        n.eventId(),
        n.workspaceId(),
        n.recipientId(),
        n.assignmentId(),
        Timestamp.from(n.createdAt()),
        n.emailStatus().name(),
        Timestamp.from(n.createdAt()),
        n.recipientId());
  }

  public List<Notice> inbox(UUID accountId, int page, int size) {
    return jdbc.query(
        "select * from notification.notices where recipient_id = ? and in_app_visible order by created_at desc, id desc limit ? offset ?",
        this::row,
        accountId,
        size + 1,
        (long) page * size);
  }

  public List<Notice> moderationInbox(UUID accountId, int page, int size) {
    return jdbc.query(
        """
        SELECT * FROM notification.notices WHERE recipient_id = ? AND kind = 'MODERATION'
        ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?
        """,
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

  public void enqueueLockEmail(ModerationLockEmail email, Instant now) {
    jdbc.update(
        """
        INSERT INTO notification.moderation_lock_emails
          (decision_id,recipient_id,appeal_deadline,correlation_id,next_attempt_at)
        VALUES (?,?,?,?,?) ON CONFLICT(decision_id) DO NOTHING
        """,
        email.decisionId(),
        email.recipientId(),
        Timestamp.from(email.appealDeadline()),
        email.correlationId(),
        Timestamp.from(now));
  }

  public List<ModerationLockEmail> lockPendingModerationEmails(Instant now, int size) {
    return jdbc.query(
        """
        SELECT decision_id,recipient_id,appeal_deadline,correlation_id,attempts
        FROM notification.moderation_lock_emails WHERE status = 'PENDING' AND next_attempt_at <= ?
        ORDER BY next_attempt_at, decision_id LIMIT ? FOR UPDATE SKIP LOCKED
        """,
        (rs, index) ->
            new ModerationLockEmail(
                rs.getObject("decision_id", UUID.class),
                rs.getObject("recipient_id", UUID.class),
                rs.getTimestamp("appeal_deadline").toInstant(),
                rs.getString("correlation_id"),
                rs.getInt("attempts")),
        Timestamp.from(now),
        size);
  }

  public void moderationEmailDelivery(
      ModerationLockEmail email, DeliveryStatus status, int attempts, Instant next) {
    jdbc.update(
        """
        UPDATE notification.moderation_lock_emails SET status = ?, attempts = ?, next_attempt_at = ?
        WHERE decision_id = ?
        """,
        status.name(),
        attempts,
        Timestamp.from(next),
        email.decisionId());
  }

  private Notice row(ResultSet rs, int index) throws SQLException {
    Timestamp read = rs.getTimestamp("read_at");
    NotificationType kind = NotificationType.valueOf(rs.getString("kind"));
    return new Notice(
        rs.getObject("id", UUID.class),
        rs.getObject("event_id", UUID.class),
        rs.getObject("workspace_id", UUID.class),
        rs.getObject("recipient_id", UUID.class),
        rs.getObject("assignment_id", UUID.class),
        rs.getTimestamp("created_at").toInstant(),
        read == null ? null : read.toInstant(),
        DeliveryStatus.valueOf(rs.getString("email_status")),
        rs.getInt("attempts"),
        kind,
        kind == NotificationType.ASSIGNMENT ? Notice.TITLE : rs.getString("title"),
        kind == NotificationType.ASSIGNMENT ? Notice.BODY : rs.getString("body"));
  }
}
