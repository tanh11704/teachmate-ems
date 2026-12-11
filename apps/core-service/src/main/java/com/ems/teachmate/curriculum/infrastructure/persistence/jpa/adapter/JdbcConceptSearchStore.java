package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.port.out.ConceptSearchStore;
import com.ems.teachmate.curriculum.application.query.ConceptSearchResult;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcConceptSearchStore implements ConceptSearchStore {
  private final NamedParameterJdbcTemplate jdbc;

  JdbcConceptSearchStore(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<ConceptSearchResult> search(
      TenantContext tenant, UUID subjectId, String query, int limit) {
    // PostgreSQL text cannot contain a zero byte, so such a substring cannot match any name.
    if (query.indexOf('\0') >= 0) {
      return List.of();
    }
    String sql =
        """
        SELECT c.id, c.subject_id, ch.id AS chapter_id, ch.name AS chapter_name,
               l.id AS lesson_id, l.name AS lesson_name, c.name, c.description, c.status
        FROM curriculum.concepts c
        JOIN curriculum.topics l ON l.id = c.topic_id AND l.workspace_id = c.workspace_id
        JOIN curriculum.topics ch ON ch.id = l.parent_id AND ch.workspace_id = c.workspace_id
        WHERE c.workspace_id = :workspace AND c.subject_id = :subject AND c.name ILIKE :q ESCAPE '\\'
        ORDER BY ch.sort_order, ch.id, l.sort_order, l.id, c.sort_order, c.id
        LIMIT :limit
        """;
    String pattern =
        "%" + query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    MapSqlParameterSource parameters =
        new MapSqlParameterSource("workspace", tenant.tenantId())
            .addValue("subject", subjectId)
            .addValue("q", pattern)
            .addValue("limit", limit);
    return jdbc.query(
        sql,
        parameters,
        (row, index) ->
            new ConceptSearchResult(
                row.getObject("id", UUID.class),
                row.getObject("subject_id", UUID.class),
                row.getObject("chapter_id", UUID.class),
                row.getString("chapter_name"),
                row.getObject("lesson_id", UUID.class),
                row.getString("lesson_name"),
                row.getString("name"),
                row.getString("description"),
                row.getString("status")));
  }
}
