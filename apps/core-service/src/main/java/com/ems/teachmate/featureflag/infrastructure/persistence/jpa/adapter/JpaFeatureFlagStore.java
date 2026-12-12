package com.ems.teachmate.featureflag.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.featureflag.application.port.out.FeatureFlagStore;
import com.ems.teachmate.featureflag.domain.exception.*;
import com.ems.teachmate.featureflag.domain.model.*;
import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.entity.*;
import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.mapper.FeatureFlagPersistenceMapper;
import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.repository.*;
import java.sql.*;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JpaFeatureFlagStore implements FeatureFlagStore {
  private final JpaFeatureFlagRepository flags;
  private final JpaFlagRuleRepository rules;
  private final FeatureFlagPersistenceMapper mapper;
  private final JdbcTemplate jdbc;

  public JpaFeatureFlagStore(
      JpaFeatureFlagRepository flags,
      JpaFlagRuleRepository rules,
      FeatureFlagPersistenceMapper mapper,
      JdbcTemplate jdbc) {
    this.flags = flags;
    this.rules = rules;
    this.mapper = mapper;
    this.jdbc = jdbc;
  }

  public List<FeatureFlag> findAll() {
    return flags.findAll(org.springframework.data.domain.Sort.by("key")).stream()
        .map(this::domain)
        .toList();
  }

  public Optional<FeatureFlag> findByKey(FlagKey key) {
    return flags.findByKey(key.value()).map(this::domain);
  }

  @Override
  public boolean readEnabled(FlagKey key, FlagEnvironment environment, UUID tenantId) {
    // A savepoint keeps a failed SQL read from aborting the caller's transaction.
    // The caller and flag read share one pooled connection.
    return Boolean.TRUE.equals(
        jdbc.execute(
            (ConnectionCallback<Boolean>)
                connection -> {
                  Savepoint flagRead =
                      connection.getAutoCommit() ? null : connection.setSavepoint();
                  try (PreparedStatement statement =
                      connection.prepareStatement(
                          """
          SELECT rules.enabled FROM feature_flag.flags flags
          JOIN feature_flag.flag_rules rules ON rules.flag_id = flags.id
          WHERE flags.key = ? AND rules.environment = ?
            AND (rules.tenant_id = ? OR rules.tenant_id IS NULL)
          ORDER BY rules.tenant_id NULLS LAST LIMIT 1
          """)) {
                    statement.setString(1, key.value());
                    statement.setString(2, environment.name());
                    statement.setObject(3, tenantId, Types.OTHER);
                    try (ResultSet result = statement.executeQuery()) {
                      return result.next() && result.getBoolean(1);
                    }
                  } catch (SQLException error) {
                    if (flagRead != null) connection.rollback(flagRead);
                    throw error;
                  } finally {
                    if (flagRead != null) connection.releaseSavepoint(flagRead);
                  }
                }));
  }

  private FeatureFlag domain(FeatureFlagEntity entity) {
    return mapper.toDomain(
        entity, rules.findByFlagId(entity.getId()).stream().map(mapper::toDomain).toList());
  }

  public void insert(FeatureFlag flag) {
    try {
      flags.saveAndFlush(mapper.toEntity(flag));
    } catch (DataIntegrityViolationException e) {
      if (e.getMostSpecificCause().getMessage().contains("flags_key_key"))
        throw new FeatureFlagKeyTakenException();
      throw e;
    }
  }

  public void bumpRevision(UUID id, int revision) {
    if (flags.bumpRevision(id, revision) != 1) throw new FeatureFlagConflictException();
  }

  public void saveRule(UUID id, FlagRule rule) {
    UUID ruleId =
        rules
            .findRule(id, rule.environment(), rule.tenantId())
            .map(FlagRuleEntity::getId)
            .orElseGet(UUID::randomUUID);
    rules.saveAndFlush(
        new FlagRuleEntity(
            ruleId,
            id,
            rule.environment(),
            rule.tenantId(),
            rule.enabled(),
            rule.updatedBy(),
            rule.updatedAt()));
  }

  public void deleteRule(UUID id, FlagEnvironment env, UUID tenantId) {
    rules.findRule(id, env, tenantId).ifPresent(rules::delete);
    rules.flush();
  }
}
