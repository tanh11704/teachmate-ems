package com.ems.teachmate;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class DatabaseMigrationTests {

  @Autowired Flyway flyway;

  // Schema/catalog and Flyway metadata have no JPA entity; JDBC is intentional here.
  @Autowired JdbcTemplate jdbcTemplate;

  @Test
  void baselineMigrationCreatesOwnedSchemasAndHistory() {
    List<String> schemas =
        jdbcTemplate.queryForList(
            "SELECT schema_name FROM information_schema.schemata "
                + "WHERE schema_name IN ('platform', 'identity', 'organization', 'classroom', "
                + "'curriculum', 'questionbank', 'assessment', 'attempt') ORDER BY schema_name",
            String.class);
    assertThat(schemas)
        .containsExactly(
            "assessment",
            "attempt",
            "classroom",
            "curriculum",
            "identity",
            "organization",
            "platform",
            "questionbank");
    Integer applied =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM public.flyway_schema_history "
                + "WHERE version IN ('202609180001', '202609180002') AND success = true",
            Integer.class);
    assertThat(applied).isEqualTo(2);
    Integer publicationTables =
        jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'platform' "
                + "AND table_name IN ('event_publication', 'event_publication_archive')",
            Integer.class);
    assertThat(publicationTables).isEqualTo(2);
    assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
  }

  @Test
  void importTableIsCreatedInOneMigrationWithoutAReviewDefault() {
    assertThat(
            jdbcTemplate.queryForObject(
                "select count(*) from public.flyway_schema_history where version in ('202611080000','202611080001') and success=true",
                Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "select column_default from information_schema.columns where table_schema='questionbank' and table_name='question_imports' and column_name='status'",
                String.class))
        .isNull();
    assertThat(
            jdbcTemplate.queryForObject(
                "select is_nullable from information_schema.columns where table_schema='questionbank' and table_name='question_imports' and column_name='candidates'",
                String.class))
        .isEqualTo("YES");
  }

  @Test
  void collaboratorMigrationHasTenantForeignKeyAndLiveUniqueness() {
    assertThat(
            jdbcTemplate.queryForObject(
                "select count(*) from public.flyway_schema_history where version='202611250001' and success=true",
                Integer.class))
        .isEqualTo(1);
    String index =
        jdbcTemplate.queryForObject(
            "select indexdef from pg_indexes where schemaname='classroom' and indexname='uq_classroom_live_collaborator'",
            String.class);
    assertThat(index)
        .contains("UNIQUE", "workspace_id", "classroom_id", "account_id", "PENDING", "ACTIVE");
    assertThat(
            jdbcTemplate.queryForObject(
                "select count(*) from information_schema.table_constraints where table_schema='classroom' and table_name='collaborators' and constraint_type='FOREIGN KEY'",
                Integer.class))
        .isEqualTo(4);
  }

  @Test
  void migrationCanRunAgainWithoutChangingSchema() {
    assertThat(flyway.migrate().migrationsExecuted).isZero();
  }
}
