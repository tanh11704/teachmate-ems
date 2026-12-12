package com.ems.teachmate.consent.infrastructure.persistence.jpa.adapter;

import static com.ems.teachmate.consent.infrastructure.persistence.jpa.adapter.JdbcProcessingPolicyStore.timestamp;

import com.ems.teachmate.consent.application.port.out.AgeDeclarationStore;
import com.ems.teachmate.consent.application.port.out.JurisdictionStore;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcStudentPolicyFactsStore implements AgeDeclarationStore, JurisdictionStore {
  private final JdbcTemplate jdbc;

  public Optional<String> latest(UUID studentId, UUID policyId, Instant asOf) {
    return jdbc
        .queryForList(
            """
        SELECT age_group_code FROM consent.student_age_declarations
        WHERE student_account_id = ? AND policy_id = ? AND declared_at <= ?
            ORDER BY declaration_order DESC LIMIT 1
        """,
            String.class,
            studentId,
            policyId,
            timestamp(asOf))
        .stream()
        .findFirst();
  }

  public void append(UUID studentId, UUID policyId, String ageGroupCode, Instant now) {
    jdbc.update(
        """
        INSERT INTO consent.student_age_declarations (id, student_account_id, policy_id, age_group_code, declared_at)
        VALUES (?, ?, ?, ?, ?)
        """,
        UUID.randomUUID(),
        studentId,
        policyId,
        ageGroupCode,
        timestamp(now));
  }

  public Optional<String> verifiedJurisdiction(UUID studentId, Instant now) {
    return jdbc
        .queryForList(
            """
        SELECT jurisdiction FROM consent.student_jurisdictions
        WHERE student_account_id = ? AND verified_at <= ?
        """,
            String.class,
            studentId,
            timestamp(now))
        .stream()
        .findFirst();
  }
}
