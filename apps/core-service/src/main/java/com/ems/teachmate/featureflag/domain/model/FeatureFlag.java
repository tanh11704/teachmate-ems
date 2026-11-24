package com.ems.teachmate.featureflag.domain.model;

import com.ems.teachmate.featureflag.domain.exception.*;
import java.time.Instant;
import java.util.*;

public record FeatureFlag(
    UUID id,
    FlagKey key,
    String name,
    String description,
    int revision,
    List<FlagRule> rules,
    UUID createdBy,
    Instant createdAt) {
  public FeatureFlag {
    rules = List.copyOf(rules);
    if (name == null
        || name.isBlank()
        || name.length() > 120
        || (description != null && description.length() > 500)
        || revision < 1) throw new InvalidFlagRuleException();
    Objects.requireNonNull(id);
    Objects.requireNonNull(key);
    Objects.requireNonNull(createdBy);
    Objects.requireNonNull(createdAt);
  }

  public static FeatureFlag create(
      UUID id, FlagKey key, String name, String description, UUID actor, Instant now) {
    return new FeatureFlag(id, key, name, description, 1, List.of(), actor, now);
  }

  public FeatureFlag withRule(
      int expectedRevision,
      FlagEnvironment env,
      UUID tenantId,
      FlagState state,
      UUID actor,
      Instant now) {
    if (expectedRevision != revision) throw new FeatureFlagConflictException();
    if (env == null || state == null || actor == null || now == null)
      throw new InvalidFlagRuleException();
    List<FlagRule> next = new ArrayList<>(rules);
    boolean removed =
        next.removeIf(r -> r.environment() == env && Objects.equals(r.tenantId(), tenantId));
    if (state == FlagState.INHERIT && !removed) throw new InvalidFlagRuleException();
    if (state != FlagState.INHERIT)
      next.add(new FlagRule(env, tenantId, state == FlagState.ON, actor, now));
    return new FeatureFlag(id, key, name, description, revision + 1, next, createdBy, createdAt);
  }

  public FlagEvaluation evaluate(FlagEnvironment env, UUID tenantId) {
    if (tenantId != null)
      for (FlagRule r : rules)
        if (r.environment() == env && tenantId.equals(r.tenantId()))
          return new FlagEvaluation(key.value(), r.enabled(), EvaluationSource.TENANT_RULE, env);
    for (FlagRule r : rules)
      if (r.environment() == env && r.tenantId() == null)
        return new FlagEvaluation(key.value(), r.enabled(), EvaluationSource.ENVIRONMENT_RULE, env);
    return new FlagEvaluation(key.value(), false, EvaluationSource.DEFAULT_OFF, env);
  }
}
