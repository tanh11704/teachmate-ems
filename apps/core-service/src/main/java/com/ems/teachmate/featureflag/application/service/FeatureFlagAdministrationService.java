package com.ems.teachmate.featureflag.application.service;

import com.ems.teachmate.audit.application.command.RecordAuditCommand;
import com.ems.teachmate.audit.application.port.in.AuditTrailRecorder;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.featureflag.application.command.*;
import com.ems.teachmate.featureflag.application.exception.InvalidFlagChangeQueryException;
import com.ems.teachmate.featureflag.application.port.in.*;
import com.ems.teachmate.featureflag.application.port.out.*;
import com.ems.teachmate.featureflag.application.query.*;
import com.ems.teachmate.featureflag.domain.exception.*;
import com.ems.teachmate.featureflag.domain.model.*;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
@PreAuthorize("hasAuthority('PERMISSION_SYSTEM_MANAGE')")
public class FeatureFlagAdministrationService implements FeatureFlagAdministrationUseCase {
  private final FeatureFlagStore store;
  private final FeatureFlagChangeLog log;
  private final AccountLookupUseCase accounts;
  private final FeatureFlagQueryUseCase query;
  private final FlagEnvironmentProvider environment;
  private final Clock clock;
  private final AuditTrailRecorder recorder;

  public FeatureFlagAdministrationService(
      FeatureFlagStore store,
      FeatureFlagChangeLog log,
      AccountLookupUseCase accounts,
      FeatureFlagQueryUseCase query,
      FlagEnvironmentProvider environment,
      Clock clock,
      AuditTrailRecorder recorder) {
    this.store = store;
    this.log = log;
    this.accounts = accounts;
    this.query = query;
    this.environment = environment;
    this.clock = clock;
    this.recorder = recorder;
  }

  @Transactional(readOnly = true)
  public List<FeatureFlag> list() {
    return store.findAll();
  }

  @Transactional(readOnly = true)
  public FeatureFlag get(FlagKey key) {
    return store.findByKey(key).orElseThrow(FeatureFlagNotFoundException::new);
  }

  public FeatureFlag create(CreateFeatureFlagCommand c) {
    reason(c.reason());
    Instant now = now();
    FeatureFlag flag =
        FeatureFlag.create(UUID.randomUUID(), c.key(), c.name(), c.description(), c.actor(), now);
    store.insert(flag);
    recordChange(
        flag.id(),
        c.actor(),
        FeatureFlagChangeType.FLAG_CREATED,
        null,
        null,
        null,
        Map.of("key", flag.key().value(), "enabled", false),
        c.reason(),
        now);
    return flag;
  }

  public FeatureFlag setRule(SetFlagRuleCommand c) {
    reason(c.reason());
    if (c.tenantId() != null && accounts.workspaceType(c.tenantId()).isEmpty())
      throw new FlagTenantNotFoundException();
    FeatureFlag old = get(c.key());
    Instant now = now();
    FeatureFlag next =
        old.withRule(
            c.expectedRevision(), c.environment(), c.tenantId(), c.state(), c.actor(), now);
    store.bumpRevision(old.id(), c.expectedRevision());
    if (c.state() == FlagState.INHERIT) store.deleteRule(old.id(), c.environment(), c.tenantId());
    else
      store.saveRule(
          old.id(),
          new FlagRule(c.environment(), c.tenantId(), c.state() == FlagState.ON, c.actor(), now));
    Map<String, Object> before =
        old.rules().stream()
            .filter(
                r ->
                    r.environment() == c.environment()
                        && Objects.equals(r.tenantId(), c.tenantId()))
            .findFirst()
            .map(r -> Map.<String, Object>of("enabled", r.enabled()))
            .orElse(null);
    recordChange(
        old.id(),
        c.actor(),
        c.state() == FlagState.INHERIT
            ? FeatureFlagChangeType.RULE_CLEARED
            : FeatureFlagChangeType.RULE_SET,
        c.environment(),
        c.tenantId(),
        before,
        c.state() == FlagState.INHERIT
            ? Map.of("state", "INHERIT")
            : Map.of("enabled", c.state() == FlagState.ON),
        c.reason(),
        now);
    return next;
  }

  @Transactional(readOnly = true)
  public FlagChangePage changes(FlagKey key, int limit, FlagChangeCursor cursor) {
    if (limit < 1 || limit > 100)
      throw new InvalidFlagChangeQueryException("limit", "Số lượng bản ghi phải từ 1 đến 100.");
    return log.find(key, limit, cursor);
  }

  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  public FlagEvaluation evaluate(String key, UUID tenantId) {
    return query.evaluate(key, tenantId);
  }

  public FlagEnvironment currentEnvironment() {
    return environment.parsedEnvironment();
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }

  private void reason(String reason) {
    if (reason == null || reason.isBlank() || reason.length() > 500)
      throw new InvalidFlagRuleException();
  }

  private void recordChange(
      UUID id,
      UUID actor,
      FeatureFlagChangeType type,
      FlagEnvironment env,
      UUID tenant,
      Map<String, Object> before,
      Map<String, Object> after,
      String reason,
      Instant now) {
    log.record(id, actor, type, env, tenant, before, after, reason, now);
    recorder.record(
        new RecordAuditCommand(
            AuditSource.FEATURE_FLAG,
            type.name(),
            actor,
            tenant,
            "FEATURE_FLAG",
            id.toString(),
            reason,
            before,
            after,
            now));
  }
}
