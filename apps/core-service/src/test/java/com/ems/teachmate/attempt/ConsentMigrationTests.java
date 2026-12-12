package com.ems.teachmate.attempt;

import static com.ems.teachmate.support.ConsentTestPolicy.FLAG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// Isolate the Testcontainers database from API tests that publish a policy and create the flag.
@SpringBootTest(
    properties = {"teachmate.notification.mail.enabled=false", "tm185.test.migration=true"})
class ConsentMigrationTests extends ConsentAttemptFixture {
  private static final String VERSION = "202612120003";
  private static final List<String> HISTORY =
      List.of(
          "identity.accounts",
          "classroom.enrollments",
          "guardian.links",
          "attempt.attempts",
          "attempt.attempt_answers");

  @Autowired Flyway flyway;
  @Autowired PlatformTransactionManager transactions;

  @Test
  void migrateEmptyAndReplayAgainstPopulatedLegacyRowsWithoutChangingTheirContents()
      throws Exception {
    assertThat(flyway.info().applied())
        .anySatisfy(
            migration -> assertThat(migration.getVersion().getVersion()).isEqualTo(VERSION));
    assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
    assertEmpty();
    Scenario s = scenario(1, 0, -10, 600);
    at(NOW);
    linkedParent(s.student());
    String attemptId = data(start(s.student(), s.assignmentId()), 201).path("attemptId").asString();
    data(
        call(
            s.student(),
            put(PATH + "/" + attemptId + "/answers/" + s.question()),
            Map.of("selectedKey", "B", "expectedVersion", 0)),
        200);

    String sql =
        new ClassPathResource("db/migration/V" + VERSION + "__create_guardian_consent.sql")
            .getContentAsString(StandardCharsets.UTF_8);
    new TransactionTemplate(transactions)
        .executeWithoutResult(
            transaction -> {
              Map<String, List<String>> legacy = new LinkedHashMap<>();
              for (String table : HISTORY) {
                legacy.put(table, snapshot(table));
                assertThat(legacy.get(table)).as(table).isNotEmpty();
              }
              // Restore the pre-TM-185 schema inside a rollback-only transaction in the test
              // database.
              jdbc.execute("DROP SCHEMA consent CASCADE");
              jdbc.update(
                  "DELETE FROM identity.role_permissions WHERE permission_code IN ('CHILD_CONSENT_MANAGE','CONSENT_POLICY_MANAGE')");
              jdbc.update(
                  "DELETE FROM identity.permissions WHERE code IN ('CHILD_CONSENT_MANAGE','CONSENT_POLICY_MANAGE')");
              jdbc.execute(sql);
              assertEmpty();
              legacy.forEach(
                  (table, rows) -> assertThat(snapshot(table)).as(table).isEqualTo(rows));
              transaction.setRollbackOnly();
            });
  }

  private List<String> snapshot(String table) {
    return jdbc.queryForList(
        "SELECT to_jsonb(r)::text FROM " + table + " r ORDER BY 1", String.class);
  }

  private void assertEmpty() {
    for (String table :
        List.of(
            "processing_policies",
            "student_jurisdictions",
            "student_age_declarations",
            "guardian_consents",
            "consent_events",
            "request_receipts")) {
      assertThat(jdbc.queryForObject("SELECT count(*) FROM consent." + table, Integer.class))
          .as(table)
          .isZero();
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM feature_flag.flags WHERE key=?", Integer.class, FLAG))
        .isZero();
  }
}
