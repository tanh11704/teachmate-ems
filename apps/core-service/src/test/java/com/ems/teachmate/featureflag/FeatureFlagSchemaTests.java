package com.ems.teachmate.featureflag;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.TestcontainersConfiguration;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class FeatureFlagSchemaTests {
  @Autowired JdbcTemplate jdbc;

  @Test
  void protectsAuditDeletionAndNullTenantUniqueness() {
    UUID flag = UUID.randomUUID(),
        actor = jdbc.queryForObject("select id from identity.accounts limit 1", UUID.class);
    jdbc.update(
        "insert into feature_flag.flags values (?,?,'Test',null,1,?,now())",
        flag,
        "TEST_" + flag.toString().replace("-", "").toUpperCase(),
        actor);
    jdbc.update(
        "insert into feature_flag.flag_changes values (?,?,'FLAG_CREATED',?,null,null,null,'{}','Kiểm thử',now())",
        UUID.randomUUID(),
        actor,
        flag);
    for (String sql :
        List.of(
            "update feature_flag.flag_changes set reason='Changed' where flag_id=?",
            "delete from feature_flag.flag_changes where flag_id=?",
            "delete from feature_flag.flags where id=?"))
      assertThatThrownBy(() -> jdbc.update(sql, flag))
          .isInstanceOf(DataAccessException.class)
          .hasRootCauseInstanceOf(org.postgresql.util.PSQLException.class)
          .satisfies(
              error ->
                  assertThat(((org.postgresql.util.PSQLException) error.getCause()).getSQLState())
                      .isEqualTo("P0001"));
    String insert = "insert into feature_flag.flag_rules values (?,?,'TEST',null,true,?,now())";
    jdbc.update(insert, UUID.randomUUID(), flag, actor);
    assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), flag, actor))
        .isInstanceOf(DataAccessException.class)
        .satisfies(
            error ->
                assertThat(((org.postgresql.util.PSQLException) error.getCause()).getSQLState())
                    .isEqualTo("23505"));
  }
}
