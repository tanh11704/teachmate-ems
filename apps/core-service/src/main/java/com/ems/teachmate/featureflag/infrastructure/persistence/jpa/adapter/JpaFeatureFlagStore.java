package com.ems.teachmate.featureflag.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.featureflag.application.port.out.FeatureFlagStore;
import com.ems.teachmate.featureflag.domain.exception.*;
import com.ems.teachmate.featureflag.domain.model.*;
import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.entity.*;
import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.mapper.FeatureFlagPersistenceMapper;
import com.ems.teachmate.featureflag.infrastructure.persistence.jpa.repository.*;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
public class JpaFeatureFlagStore implements FeatureFlagStore {
  private final JpaFeatureFlagRepository flags;
  private final JpaFlagRuleRepository rules;
  private final FeatureFlagPersistenceMapper mapper;

  public JpaFeatureFlagStore(
      JpaFeatureFlagRepository flags,
      JpaFlagRuleRepository rules,
      FeatureFlagPersistenceMapper mapper) {
    this.flags = flags;
    this.rules = rules;
    this.mapper = mapper;
  }

  public List<FeatureFlag> findAll() {
    return flags.findAll(org.springframework.data.domain.Sort.by("key")).stream()
        .map(this::domain)
        .toList();
  }

  public Optional<FeatureFlag> findByKey(FlagKey key) {
    return flags.findByKey(key.value()).map(this::domain);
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
