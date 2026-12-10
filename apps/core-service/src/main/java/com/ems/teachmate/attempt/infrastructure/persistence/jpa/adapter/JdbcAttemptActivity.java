package com.ems.teachmate.attempt.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.assessment.application.port.out.AttemptActivity;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JdbcAttemptActivity implements AttemptActivity {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public boolean hasAttempts(TenantContext tenant, UUID assessmentId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS (
          SELECT 1 FROM attempt.attempts WHERE workspace_id = :workspace AND assessment_id = :assessment
        )
        """,
            Map.of("workspace", tenant.tenantId(), "assessment", assessmentId),
            Boolean.class));
  }
}
