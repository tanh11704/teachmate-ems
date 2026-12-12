package com.ems.teachmate.marketplace.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.marketplace.application.port.in.QuestionPackCatalog.Pack;
import com.ems.teachmate.marketplace.application.port.out.QuestionPackCatalogStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcQuestionPackCatalogStore implements QuestionPackCatalogStore {
  private static final String PUBLISHED =
      """
      SELECT l.pack_id, l.pack_version, l.title, l.subject, l.grade_level, l.coverage,
        l.question_count, l.published_at, p.amount, p.currency, p.license_terms
      FROM marketplace.question_pack_listings l
      JOIN marketplace.question_pack_price_versions p
        ON (p.workspace_id, p.pack_id, p.version) = (l.workspace_id, l.pack_id, l.current_price_version)
      WHERE l.workspace_id=? AND l.status='PUBLISHED'
      """;

  private final JdbcTemplate jdbc;

  @Override
  public List<Offer> browse(UUID platformId, Query query, int page, int size) {
    StringBuilder sql = new StringBuilder(PUBLISHED);
    List<Object> parameters = new ArrayList<>();
    parameters.add(platformId);
    append(sql, parameters, " AND strpos(lower(l.subject), lower(?)) > 0", query.subject());
    if (query.unclassified()) sql.append(" AND l.grade_level IS NULL");
    append(sql, parameters, " AND l.grade_level=?", query.gradeLevel());
    append(sql, parameters, " AND strpos(lower(l.coverage), lower(?)) > 0", query.coverage());
    append(sql, parameters, " AND p.amount>=?", query.minPrice());
    append(sql, parameters, " AND p.amount<=?", query.maxPrice());
    sql.append(" ORDER BY l.published_at DESC, l.pack_id DESC LIMIT ? OFFSET ?");
    parameters.add(size + 1);
    parameters.add((long) page * size);
    return jdbc.query(sql.toString(), JdbcQuestionPackCatalogStore::read, parameters.toArray());
  }

  @Override
  public Optional<Offer> findPublished(UUID platformId, UUID packId) {
    return jdbc
        .query(
            PUBLISHED + " AND l.pack_id=?", JdbcQuestionPackCatalogStore::read, platformId, packId)
        .stream()
        .findFirst();
  }

  private static void append(
      StringBuilder sql, List<Object> parameters, String clause, Object value) {
    if (value == null) return;
    sql.append(clause);
    parameters.add(value);
  }

  private static Offer read(ResultSet row, int index) throws SQLException {
    return new Offer(
        new Pack(
            row.getObject("pack_id", UUID.class),
            row.getInt("pack_version"),
            row.getString("title"),
            row.getString("subject"),
            row.getObject("grade_level", Integer.class),
            row.getString("coverage"),
            row.getInt("question_count"),
            row.getString("amount"),
            row.getString("currency"),
            row.getTimestamp("published_at").toInstant()),
        row.getString("license_terms"));
  }
}
