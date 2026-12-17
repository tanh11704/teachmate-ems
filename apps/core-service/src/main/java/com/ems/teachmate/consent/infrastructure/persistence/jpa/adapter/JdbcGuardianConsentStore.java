package com.ems.teachmate.consent.infrastructure.persistence.jpa.adapter;

import static com.ems.teachmate.consent.infrastructure.persistence.jpa.adapter.JdbcProcessingPolicyStore.*;

import com.ems.teachmate.consent.application.port.out.ConsentStore;
import com.ems.teachmate.consent.domain.model.GuardianConsent;
import com.ems.teachmate.consent.domain.model.ProcessingPurpose;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcGuardianConsentStore implements ConsentStore {
  private final JdbcTemplate jdbc;

  public void lockStudent(UUID studentId) {
    jdbc.query(
        "SELECT pg_advisory_xact_lock(hashtextextended('consent:student:' || CAST(? AS text), 0))",
        rs -> {},
        studentId);
  }

  public List<GuardianConsent> forPolicy(UUID studentId, UUID policyId) {
    return jdbc.query(
        """
        SELECT * FROM consent.guardian_consents WHERE student_account_id = ? AND policy_id = ?
        """,
        this::mapConsent,
        studentId,
        policyId);
  }

  public List<GuardianConsent> forStudent(UUID studentId) {
    return jdbc.query(
        """
        SELECT * FROM consent.guardian_consents WHERE student_account_id = ?
        ORDER BY granted_at DESC, purpose, id
        """,
        this::mapConsent,
        studentId);
  }

  public List<GuardianConsent> forGuardian(UUID studentId, UUID guardianId) {
    return jdbc.query(
        """
        SELECT * FROM consent.guardian_consents WHERE student_account_id = ? AND guardian_account_id = ?
        ORDER BY granted_at DESC, purpose, id
        """,
        this::mapConsent,
        studentId,
        guardianId);
  }

  public List<GuardianConsent> forBatch(UUID studentId, UUID guardianId, UUID batchId) {
    return jdbc.query(
        """
        SELECT * FROM consent.guardian_consents
        WHERE student_account_id = ? AND guardian_account_id = ? AND grant_batch_id = ?
        """,
        this::mapConsent,
        studentId,
        guardianId,
        batchId);
  }

  public Optional<GuardianConsent> forParty(UUID consentId, UUID accountId) {
    return jdbc
        .query(
            """
        SELECT * FROM consent.guardian_consents
        WHERE id = ? AND (guardian_account_id = ? OR student_account_id = ?)
        """,
            this::mapConsent,
            consentId,
            accountId,
            accountId)
        .stream()
        .findFirst();
  }

  public boolean hasDispute(UUID studentId, UUID guardianId, ProcessingPurpose purpose) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS (SELECT 1 FROM consent.guardian_consents
          WHERE student_account_id = ? AND guardian_account_id = ? AND purpose = ? AND status = 'DISPUTED')
        """,
            Boolean.class,
            studentId,
            guardianId,
            purpose.name()));
  }

  public void markElapsed(
      UUID studentId, UUID guardianId, UUID policyId, ProcessingPurpose purpose, Instant now) {
    jdbc.update(
        """
        UPDATE consent.guardian_consents SET status = 'EXPIRED'
        WHERE student_account_id = ? AND guardian_account_id = ? AND policy_id = ? AND purpose = ?
          AND status = 'ACTIVE' AND expires_at <= ?
        """,
        studentId,
        guardianId,
        policyId,
        purpose.name(),
        timestamp(now));
  }

  public boolean insert(GuardianConsent consent) {
    return jdbc.update(
            """
        INSERT INTO consent.guardian_consents
          (id, grant_batch_id, student_account_id, guardian_account_id, guardian_link_id, policy_id,
           purpose, status, granted_at, expires_at, guardian_email_verified_at, relationship_assertion)
        VALUES (?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?, ?, ?)
        ON CONFLICT (student_account_id, guardian_account_id, purpose, policy_id)
          WHERE status = 'ACTIVE' DO NOTHING
        """,
            consent.id(),
            consent.batchId(),
            consent.studentId(),
            consent.guardianId(),
            consent.guardianLinkId(),
            consent.policyId(),
            consent.purpose().name(),
            timestamp(consent.grantedAt()),
            timestamp(consent.expiresAt()),
            timestamp(consent.guardianEmailVerifiedAt()),
            consent.relationshipAssertion())
        == 1;
  }

  public void update(GuardianConsent consent) {
    jdbc.update(
        """
        UPDATE consent.guardian_consents SET status = ?, withdrawn_at = ?, disputed_at = ?
        WHERE id = ? AND student_account_id = ? AND guardian_account_id = ?
        """,
        consent.status().name(),
        timestamp(consent.withdrawnAt()),
        timestamp(consent.disputedAt()),
        consent.id(),
        consent.studentId(),
        consent.guardianId());
  }

  public void appendEvent(UUID consentId, UUID actorId, Action action, String reason, Instant now) {
    jdbc.update(
        """
        INSERT INTO consent.consent_events (id, consent_id, actor_account_id, action, reason, occurred_at)
        VALUES (?, ?, ?, ?, ?, ?)
        """,
        UUID.randomUUID(),
        consentId,
        actorId,
        action.name(),
        reason,
        timestamp(now));
  }

  private GuardianConsent mapConsent(ResultSet row, int index) throws SQLException {
    return new GuardianConsent(
        row.getObject("id", UUID.class),
        row.getObject("grant_batch_id", UUID.class),
        row.getObject("student_account_id", UUID.class),
        row.getObject("guardian_account_id", UUID.class),
        row.getObject("guardian_link_id", UUID.class),
        row.getObject("policy_id", UUID.class),
        ProcessingPurpose.valueOf(row.getString("purpose")),
        GuardianConsent.Status.valueOf(row.getString("status")),
        instant(row, "granted_at"),
        instant(row, "expires_at"),
        instant(row, "withdrawn_at"),
        instant(row, "disputed_at"),
        instant(row, "guardian_email_verified_at"),
        row.getString("relationship_assertion"));
  }
}
