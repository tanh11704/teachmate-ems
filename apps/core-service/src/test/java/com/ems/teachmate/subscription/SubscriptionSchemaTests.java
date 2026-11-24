package com.ems.teachmate.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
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
class SubscriptionSchemaTests {
  @Autowired JdbcTemplate jdbc;

  @Test
  void seedsPlansDefaultsAndCompleteTermsWithoutAudit() {
    assertThat(
            jdbc.queryForList(
                "SELECT code FROM subscription.plans WHERE code NOT LIKE 'TEST_%' ORDER BY code",
                String.class))
        .containsExactly("CENTER_STANDARD", "TEACHER_FREE");
    assertThat(
            jdbc.queryForList(
                """
        SELECT d.subscriber_kind || ':' || p.code FROM subscription.default_plans d
        JOIN subscription.plans p ON p.id=d.plan_id ORDER BY d.subscriber_kind
        """,
                String.class))
        .containsExactly("ORGANIZATION:CENTER_STANDARD", "PERSONAL:TEACHER_FREE");
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM subscription.plan_changes c JOIN subscription.plans p ON p.id=c.plan_id WHERE p.code IN ('TEACHER_FREE', 'CENTER_STANDARD')",
                Integer.class))
        .isZero();
    for (String code : List.of("TEACHER_FREE", "CENTER_STANDARD")) {
      UUID version = version(code);
      assertThat(
              jdbc.queryForList(
                  "SELECT feature_code FROM subscription.plan_version_features WHERE plan_version_id=? ORDER BY feature_code",
                  String.class,
                  version))
          .containsExactly("AI_CONCEPT_MAPPING", "ASSESSMENT_BLUEPRINT", "QUESTION_IMPORT");
      assertThat(
              jdbc.queryForObject(
                      "SELECT effective_from FROM subscription.plan_versions WHERE id=?",
                      OffsetDateTime.class,
                      version)
                  .toInstant())
          .isEqualTo(OffsetDateTime.parse("2026-11-01T00:00:00+07:00").toInstant());
      assertThat(
              jdbc.queryForObject(
                  "SELECT version FROM subscription.plan_versions WHERE id=?",
                  Integer.class,
                  version))
          .isEqualTo(1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT change_note FROM subscription.plan_versions WHERE id=?",
                  String.class,
                  version))
          .isEqualTo("Gói mặc định ban đầu (TM-105)");
      assertThat(
              jdbc.queryForObject(
                  "SELECT created_by FROM subscription.plan_versions WHERE id=?",
                  UUID.class,
                  version))
          .isEqualTo(UUID.fromString("00000000-0000-4000-8000-000000000002"));
      assertThat(
              jdbc.queryForList(
                  "SELECT quota_code || ':' || coalesce(limit_value::text, 'unlimited') FROM subscription.plan_version_quotas WHERE plan_version_id=? ORDER BY quota_code",
                  String.class,
                  version))
          .containsExactlyElementsOf(
              code.equals("TEACHER_FREE")
                  ? List.of("ACTIVE_STUDENTS:500", "CLASSROOMS:50", "TEACHER_SEATS:1")
                  : List.of(
                      "ACTIVE_STUDENTS:unlimited",
                      "CLASSROOMS:unlimited",
                      "TEACHER_SEATS:unlimited"));
      assertThat(
              jdbc.queryForList(
                  "SELECT DISTINCT unlimited FROM subscription.plan_version_quotas WHERE plan_version_id=?",
                  Boolean.class,
                  version))
          .containsExactly(code.equals("CENTER_STANDARD"));
    }
  }

  @Test
  void rejectsUpdatesAndDeletesOfEveryVersionTableAndAudit() {
    UUID version = version("TEACHER_FREE");
    for (String table : List.of("plan_versions", "plan_version_features", "plan_version_quotas")) {
      String key = table.equals("plan_versions") ? "id" : "plan_version_id";
      String column =
          table.equals("plan_versions")
              ? "change_note"
              : table.equals("plan_version_features") ? "feature_code" : "quota_code";
      rejected(
          "P0001",
          "UPDATE subscription." + table + " SET " + column + "=" + column + " WHERE " + key + "=?",
          version);
      rejected("P0001", "DELETE FROM subscription." + table + " WHERE " + key + "=?", version);
    }
    UUID audit = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO subscription.plan_changes (id, actor_account_id, change_type, plan_id, new_value, changed_at)
        SELECT ?, created_by, 'PLAN_CREATED', ?, '{}'::jsonb, now()
        FROM subscription.plan_versions WHERE id=?
        """,
        audit,
        testPlan(),
        version);
    rejected(
        "P0001", "UPDATE subscription.plan_changes SET new_value='{}'::jsonb WHERE id=?", audit);
    rejected("P0001", "DELETE FROM subscription.plan_changes WHERE id=?", audit);
  }

  @Test
  void protectsPlanCodeAudienceAndDeletionButAllowsNameChanges() {
    UUID id = testPlan();
    rejected("P0001", "UPDATE subscription.plans SET code='CHANGED_CODE' WHERE id=?", id);
    rejected("P0001", "UPDATE subscription.plans SET audience='CENTER' WHERE id=?", id);
    rejected("P0001", "DELETE FROM subscription.plans WHERE id=?", id);
    assertThat(jdbc.update("UPDATE subscription.plans SET name='Tên mới' WHERE id=?", id))
        .isEqualTo(1);
  }

  @Test
  void rejectsInvalidQuotaValuesAndDuplicateVersionKeys() {
    UUID version = version("TEACHER_FREE");
    for (Object[] values :
        List.of(new Object[] {-1, false}, new Object[] {null, false}, new Object[] {1, true})) {
      rejected(
          "23514",
          "INSERT INTO subscription.plan_version_quotas VALUES (?, 'TEST_QUOTA', ?, ?)",
          version,
          values[0],
          values[1]);
    }
    rejected(
        "23505",
        """
        INSERT INTO subscription.plan_versions
        SELECT ?, plan_id, version, effective_from + interval '1 day', change_note, created_by, created_at
        FROM subscription.plan_versions WHERE id=?
        """,
        UUID.randomUUID(),
        version);
    rejected(
        "23505",
        """
        INSERT INTO subscription.plan_versions
        SELECT ?, plan_id, version + 1, effective_from, change_note, created_by, created_at
        FROM subscription.plan_versions WHERE id=?
        """,
        UUID.randomUUID(),
        version);
  }

  private UUID testPlan() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO subscription.plans VALUES (?, ?, 'Gói kiểm thử', 'TEACHER', now())",
        id,
        "TEST_" + id.toString().replace("-", "").toUpperCase());
    UUID version = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO subscription.plan_versions
            (id, plan_id, version, effective_from, change_note, created_by, created_at)
        VALUES (?, ?, 1, now(), 'Gói kiểm thử ban đầu',
                '00000000-0000-4000-8000-000000000002', now())
        """,
        version,
        id);
    jdbc.update(
        """
        INSERT INTO subscription.plan_version_quotas
            (plan_version_id, quota_code, limit_value, unlimited)
        SELECT ?, code, 1, false
        FROM (VALUES ('ACTIVE_STUDENTS'), ('CLASSROOMS'), ('TEACHER_SEATS')) AS quotas(code)
        """,
        version);
    return id;
  }

  private UUID version(String code) {
    return jdbc.queryForObject(
        "SELECT v.id FROM subscription.plan_versions v JOIN subscription.plans p ON p.id=v.plan_id WHERE p.code=? AND v.version=1",
        UUID.class,
        code);
  }

  private void rejected(String sqlState, String sql, Object... args) {
    assertThatThrownBy(() -> jdbc.update(sql, args))
        .isInstanceOf(DataAccessException.class)
        .rootCause()
        .isInstanceOf(PSQLException.class)
        .extracting("SQLState")
        .isEqualTo(sqlState);
  }
}
