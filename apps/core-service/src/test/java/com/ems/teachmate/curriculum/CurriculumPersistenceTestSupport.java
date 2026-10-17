package com.ems.teachmate.curriculum;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Adapter tests against a real PostgreSQL schema migrated by Flyway. */
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
abstract class CurriculumPersistenceTestSupport {
  /** PostgreSQL keeps microseconds, so domain timestamps must match after a round trip. */
  static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

  @Autowired JdbcTemplate jdbc;

  TenantContext newTeacherWorkspace() {
    UUID accountId = UUID.randomUUID();
    UUID workspaceId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO identity.accounts (id, email, password_hash) VALUES (?, ?, 'test-hash')",
        accountId,
        "curriculum-" + accountId + "@example.test");
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Không gian cá nhân', 'PERSONAL')",
        workspaceId);
    return new TenantContext(workspaceId, accountId, "curriculum-test");
  }
}
