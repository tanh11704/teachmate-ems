package com.ems.teachmate.platform.infrastructure.persistence;

import com.ems.teachmate.platform.application.port.out.CreateReceiptStore;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JdbcCreateReceiptStore implements CreateReceiptStore {
  private final JdbcTemplate jdbc;

  @Override
  public void lock(Scope s) {
    jdbc.query(
        "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
        rs -> {},
        "rest-create:"
            + s.tenantId()
            + ":"
            + s.actorId()
            + ":"
            + s.operation()
            + ":"
            + s.keyHash());
  }

  @Override
  public Optional<Receipt> find(Scope s) {
    List<Receipt> rows =
        jdbc.query(
            "SELECT body_hash, response, expires_at FROM platform.create_receipts WHERE tenant_id=? AND actor_id=? AND operation=? AND key_hash=?",
            (rs, n) ->
                new Receipt(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()),
            s.tenantId(),
            s.actorId(),
            s.operation(),
            s.keyHash());
    return rows.stream().findFirst();
  }

  @Override
  public void save(Scope s, Receipt r) {
    jdbc.update(
        """
        INSERT INTO platform.create_receipts (tenant_id, actor_id, operation, key_hash, body_hash, response, expires_at)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT (tenant_id, actor_id, operation, key_hash) DO UPDATE
        SET body_hash=EXCLUDED.body_hash, response=EXCLUDED.response, expires_at=EXCLUDED.expires_at
        """,
        s.tenantId(),
        s.actorId(),
        s.operation(),
        s.keyHash(),
        r.bodyHash(),
        r.response(),
        Timestamp.from(r.expiresAt()));
  }
}
