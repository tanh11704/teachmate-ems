package com.ems.teachmate.consent.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.consent.application.port.out.ConsentRequestStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcConsentRequestStore implements ConsentRequestStore {
  private final JdbcTemplate jdbc;

  public void lockGrantKey(TenantContext actor, String key) {
    jdbc.query(
        "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
        rs -> {},
        "consent:grant:" + actor.accountId() + ":" + actor.tenantId() + ":" + key);
  }

  public Optional<Receipt> findGrant(TenantContext actor, String key) {
    return jdbc
        .query(
            """
        SELECT payload_hash, response_id FROM consent.request_receipts
        WHERE actor_account_id = ? AND workspace_id = ? AND operation = 'GRANT' AND request_key = ?
        """,
            (row, index) ->
                new Receipt(
                    row.getString("payload_hash"), row.getObject("response_id", UUID.class)),
            actor.accountId(),
            actor.tenantId(),
            key)
        .stream()
        .findFirst();
  }

  public void saveGrant(TenantContext actor, String key, Receipt receipt) {
    jdbc.update(
        """
        INSERT INTO consent.request_receipts (actor_account_id, workspace_id, operation, request_key,
          payload_hash, response_id) VALUES (?, ?, 'GRANT', ?, ?, ?)
        """,
        actor.accountId(),
        actor.tenantId(),
        key,
        receipt.payloadHash(),
        receipt.responseId());
  }
}
