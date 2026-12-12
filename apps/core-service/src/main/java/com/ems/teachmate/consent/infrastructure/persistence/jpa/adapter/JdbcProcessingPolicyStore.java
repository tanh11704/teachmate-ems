package com.ems.teachmate.consent.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.consent.application.port.out.PolicyStore;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy.AgeGroupRule;
import com.ems.teachmate.consent.domain.model.ProcessingPolicy.PurposeRule;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Repository
@RequiredArgsConstructor
class JdbcProcessingPolicyStore implements PolicyStore {
  private static final TypeReference<List<AgeGroupRule>> AGE_GROUPS = new TypeReference<>() {};
  private static final TypeReference<List<PurposeRule>> PURPOSES = new TypeReference<>() {};
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;

  public boolean hasPublished() {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM consent.processing_policies WHERE status = 'PUBLISHED')",
            Boolean.class));
  }

  public Optional<ProcessingPolicy> published(String jurisdiction) {
    return jdbc
        .query(
            """
        SELECT * FROM consent.processing_policies WHERE jurisdiction = ? AND status = 'PUBLISHED'
        """,
            this::mapPolicy,
            jurisdiction)
        .stream()
        .findFirst();
  }

  public Optional<ProcessingPolicy> find(UUID id) {
    return jdbc
        .query("SELECT * FROM consent.processing_policies WHERE id = ?", this::mapPolicy, id)
        .stream()
        .findFirst();
  }

  public void lockJurisdiction(String jurisdiction) {
    jdbc.query(
        "SELECT pg_advisory_xact_lock(hashtextextended('consent:policy:' || ?, 0))",
        rs -> {},
        jurisdiction);
  }

  public boolean insert(ProcessingPolicy draft) {
    return jdbc.update(
            """
        INSERT INTO consent.processing_policies
          (id, jurisdiction, version, status, effective_from, effective_to, age_groups, purposes, created_by)
        VALUES (?, ?, ?, 'DRAFT', ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), ?)
        ON CONFLICT (jurisdiction, version) DO NOTHING
        """,
            draft.id(),
            draft.jurisdiction(),
            draft.version(),
            timestamp(draft.effectiveFrom()),
            timestamp(draft.effectiveTo()),
            json.writeValueAsString(draft.ageGroups()),
            json.writeValueAsString(draft.purposes()),
            draft.createdBy())
        == 1;
  }

  public void updateDraft(ProcessingPolicy draft) {
    jdbc.update(
        """
        UPDATE consent.processing_policies
        SET effective_from = ?, effective_to = ?, age_groups = CAST(? AS jsonb), purposes = CAST(? AS jsonb)
        WHERE id = ? AND status = 'DRAFT'
        """,
        timestamp(draft.effectiveFrom()),
        timestamp(draft.effectiveTo()),
        json.writeValueAsString(draft.ageGroups()),
        json.writeValueAsString(draft.purposes()),
        draft.id());
  }

  public void deleteDraft(UUID id) {
    jdbc.update("DELETE FROM consent.processing_policies WHERE id = ? AND status = 'DRAFT'", id);
  }

  public boolean hasPublishedVersionAtLeast(String jurisdiction, int version) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS (SELECT 1 FROM consent.processing_policies
          WHERE jurisdiction = ? AND version >= ? AND status IN ('PUBLISHED', 'RETIRED'))
        """,
            Boolean.class,
            jurisdiction,
            version));
  }

  public void publish(
      ProcessingPolicy draft, String approvalReference, UUID publisher, Instant now) {
    jdbc.update(
        """
        UPDATE consent.processing_policies SET status = 'RETIRED'
        WHERE jurisdiction = ? AND status = 'PUBLISHED'
        """,
        draft.jurisdiction());
    jdbc.update(
        """
        UPDATE consent.processing_policies SET status = 'PUBLISHED', approval_reference = ?,
          published_by = ?, published_at = ? WHERE id = ? AND status = 'DRAFT'
        """,
        approvalReference,
        publisher,
        timestamp(now),
        draft.id());
  }

  private ProcessingPolicy mapPolicy(ResultSet row, int index) throws SQLException {
    return new ProcessingPolicy(
        row.getObject("id", UUID.class),
        row.getString("jurisdiction"),
        row.getInt("version"),
        ProcessingPolicy.Status.valueOf(row.getString("status")),
        instant(row, "effective_from"),
        instant(row, "effective_to"),
        row.getString("approval_reference"),
        json.readValue(row.getString("age_groups"), AGE_GROUPS),
        json.readValue(row.getString("purposes"), PURPOSES),
        row.getObject("created_by", UUID.class),
        row.getObject("published_by", UUID.class),
        instant(row, "published_at"));
  }

  static OffsetDateTime timestamp(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }

  static Instant instant(ResultSet row, String name) throws SQLException {
    OffsetDateTime value = row.getObject(name, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }
}
