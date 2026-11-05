package com.ems.teachmate.curriculum.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.curriculum.application.command.TaxonomySeedFile;
import com.ems.teachmate.curriculum.application.port.out.TaxonomySeedStore;
import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JdbcTaxonomySeedStore implements TaxonomySeedStore {
  private final JdbcTemplate jdbc;

  @Override
  public void lockSeeding() {
    jdbc.execute("SELECT pg_advisory_xact_lock(hashtextextended('taxonomy-seed', 160))");
  }

  @Override
  public Optional<UUID> findNodeId(String key) {
    return jdbc
        .query(
            "SELECT node_id FROM curriculum.taxonomy_seed_entries WHERE key = ?",
            (row, index) -> row.getObject("node_id", UUID.class),
            key)
        .stream()
        .findFirst();
  }

  @Override
  public void append(
      String key, CurriculumNodeType type, UUID nodeId, TaxonomySeedFile file, Instant now) {
    jdbc.update(
        """
        INSERT INTO curriculum.taxonomy_seed_entries
          (key, node_type, node_id, source, author, seed_version, applied_at)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """,
        key,
        type.name(),
        nodeId,
        file.source(),
        file.author(),
        file.seedVersion(),
        Timestamp.from(now));
  }
}
