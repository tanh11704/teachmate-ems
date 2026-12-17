package com.ems.teachmate.featureflag.application.service;

import com.ems.teachmate.featureflag.application.port.in.FeatureFlagQueryUseCase;
import com.ems.teachmate.featureflag.application.port.out.*;
import com.ems.teachmate.featureflag.domain.model.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.*;
import org.springframework.stereotype.Service;

@Service
public class FeatureFlagEvaluationService implements FeatureFlagQueryUseCase {
  private static final Logger LOG = LoggerFactory.getLogger(FeatureFlagEvaluationService.class);
  private final FeatureFlagStore store;
  private final FlagEnvironmentProvider properties;

  private record CacheKey(String key, UUID tenantId, FlagEnvironment environment) {}

  private final ConcurrentHashMap<CacheKey, FlagEvaluation> lastGood = new ConcurrentHashMap<>();

  public FeatureFlagEvaluationService(FeatureFlagStore store, FlagEnvironmentProvider properties) {
    this.store = store;
    this.properties = properties;
  }

  public boolean isEnabled(String key, UUID tenantId) {
    return evaluate(key, tenantId).enabled();
  }

  @Override
  public boolean isEnabledWithoutFallback(String key, UUID tenantId) {
    FlagEnvironment env = properties.parsedEnvironment();
    if (env == null) return false;
    try {
      return store.readEnabled(new FlagKey(key), env, tenantId);
    } catch (RuntimeException e) {
      LOG.warn("Feature flag {} evaluation failed without fallback", key);
      return false;
    }
  }

  public FlagEvaluation evaluate(String key, UUID tenantId) {
    FlagEnvironment env = properties.parsedEnvironment();
    FlagKey validated;
    try {
      validated = new FlagKey(key);
    } catch (RuntimeException e) {
      LOG.warn("Feature flag evaluation failed: invalid key");
      return new FlagEvaluation(key, false, EvaluationSource.FAIL_SAFE, env);
    }
    if (env == null) return fallback(key, null, "environment");
    CacheKey cacheKey = new CacheKey(key, tenantId, env);
    try {
      Optional<FeatureFlag> flag = store.findByKey(validated);
      if (flag.isEmpty()) {
        lastGood.remove(cacheKey);
        return fallback(key, env, "unknown key");
      }
      FlagEvaluation result = flag.get().evaluate(env, tenantId);
      // Bound memory; this is emergency fallback only, never a read cache.
      if (lastGood.size() >= 10000 && !lastGood.containsKey(cacheKey)) lastGood.clear();
      lastGood.put(cacheKey, result);
      return result;
    } catch (RuntimeException e) {
      LOG.warn("Feature flag {} evaluation failed: store unavailable", key);
      return lastGood.getOrDefault(
          cacheKey, new FlagEvaluation(key, false, EvaluationSource.FAIL_SAFE, env));
    }
  }

  private FlagEvaluation fallback(String key, FlagEnvironment env, String reason) {
    LOG.warn("Feature flag {} evaluation failed: {}", key, reason);
    return new FlagEvaluation(key, false, EvaluationSource.FAIL_SAFE, env);
  }
}
