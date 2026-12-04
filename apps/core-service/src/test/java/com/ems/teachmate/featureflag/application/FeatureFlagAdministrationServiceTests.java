package com.ems.teachmate.featureflag.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.audit.application.port.out.AuditEntryStore;
import com.ems.teachmate.audit.application.service.AuditTrailRecorderService;
import com.ems.teachmate.audit.domain.model.AuditAction;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.domain.model.AuditTarget;
import com.ems.teachmate.featureflag.application.command.*;
import com.ems.teachmate.featureflag.application.port.in.FeatureFlagQueryUseCase;
import com.ems.teachmate.featureflag.application.port.out.*;
import com.ems.teachmate.featureflag.application.service.FeatureFlagAdministrationService;
import com.ems.teachmate.featureflag.domain.exception.*;
import com.ems.teachmate.featureflag.domain.model.*;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class FeatureFlagAdministrationServiceTests {
  private final AuditEntryStore audit = mock(AuditEntryStore.class);
  private final FeatureFlagStore store = mock(FeatureFlagStore.class);
  private final FeatureFlagChangeLog log = mock(FeatureFlagChangeLog.class);
  private final AccountLookupUseCase accounts = mock(AccountLookupUseCase.class);
  private final FeatureFlagQueryUseCase query = mock(FeatureFlagQueryUseCase.class);
  private final Instant now = Instant.parse("2026-11-23T01:02:03.123456789Z");
  private final UUID actor = UUID.randomUUID();
  private final FlagKey key = new FlagKey("TEST_FLAG");
  private final FeatureFlagAdministrationService service =
      new FeatureFlagAdministrationService(
          store,
          log,
          accounts,
          query,
          () -> FlagEnvironment.TEST,
          Clock.fixed(now, ZoneOffset.UTC),
          new AuditTrailRecorderService(audit, () -> "test-correlation"));

  @Test
  void createsOffWithActorReasonAndMicrosecondAudit() {
    FeatureFlag flag =
        service.create(new CreateFeatureFlagCommand(key, "Thử nghiệm", null, "Khởi tạo", actor));
    assertTrail(
        flag.id(),
        "FLAG_CREATED",
        null,
        "Khởi tạo",
        null,
        Map.of("key", key.value(), "enabled", false));
    assertThat(flag.rules()).isEmpty();
    assertThat(flag.createdAt()).isEqualTo(now.truncatedTo(ChronoUnit.MICROS));
    verify(store).insert(flag);
    verify(log)
        .record(
            eq(flag.id()),
            eq(actor),
            eq(FeatureFlagChangeType.FLAG_CREATED),
            isNull(),
            isNull(),
            isNull(),
            argThat(value -> value.get("enabled").equals(false)),
            eq("Khởi tạo"),
            eq(flag.createdAt()));
  }

  @Test
  void rejectsBadReasonUnknownTenantAndStaleRevisionWithoutWrites() {
    for (String reason : Arrays.asList(null, "", " ", "x".repeat(501))) {
      assertThatThrownBy(
              () -> service.create(new CreateFeatureFlagCommand(key, "Test", null, reason, actor)))
          .isInstanceOf(InvalidFlagRuleException.class);
    }
    UUID tenant = UUID.randomUUID();
    when(accounts.workspaceType(tenant)).thenReturn(Optional.empty());
    assertThatThrownBy(
            () ->
                service.setRule(
                    new SetFlagRuleCommand(
                        key, 1, FlagEnvironment.TEST, tenant, FlagState.ON, "Bật", actor)))
        .isInstanceOf(FlagTenantNotFoundException.class);
    FeatureFlag flag = FeatureFlag.create(UUID.randomUUID(), key, "Test", null, actor, now);
    when(store.findByKey(key)).thenReturn(Optional.of(flag));
    assertThatThrownBy(
            () ->
                service.setRule(
                    new SetFlagRuleCommand(
                        key, 2, FlagEnvironment.TEST, null, FlagState.ON, "Bật", actor)))
        .isInstanceOf(FeatureFlagConflictException.class);
    verify(store, never()).bumpRevision(any(), anyInt());
    verifyNoInteractions(log, audit);
  }

  @Test
  void changesRuleWithCasAndAuditsPreviousValue() {
    FeatureFlag flag =
        FeatureFlag.create(UUID.randomUUID(), key, "Test", null, actor, now)
            .withRule(1, FlagEnvironment.TEST, null, FlagState.ON, actor, now);
    when(store.findByKey(key)).thenReturn(Optional.of(flag));
    FeatureFlag result =
        service.setRule(
            new SetFlagRuleCommand(
                key, 2, FlagEnvironment.TEST, null, FlagState.INHERIT, "Rollback", actor));
    assertTrail(
        flag.id(),
        "RULE_CLEARED",
        null,
        "Rollback",
        Map.of("enabled", true),
        Map.of("state", "INHERIT"));
    assertThat(result.revision()).isEqualTo(3);
    assertThat(result.rules()).isEmpty();
    verify(store).bumpRevision(flag.id(), 2);
    verify(store).deleteRule(flag.id(), FlagEnvironment.TEST, null);
    verify(log)
        .record(
            eq(flag.id()),
            eq(actor),
            eq(FeatureFlagChangeType.RULE_CLEARED),
            eq(FlagEnvironment.TEST),
            isNull(),
            eq(Map.of("enabled", true)),
            eq(Map.of("state", "INHERIT")),
            eq("Rollback"),
            eq(now.truncatedTo(ChronoUnit.MICROS)));
  }

  @Test
  void setsTenantRule() {
    UUID tenant = UUID.randomUUID();
    when(accounts.workspaceType(tenant))
        .thenReturn(
            Optional.of(com.ems.teachmate.identity.domain.model.WorkspaceType.ORGANIZATION));
    FeatureFlag flag = FeatureFlag.create(UUID.randomUUID(), key, "Test", null, actor, now);
    when(store.findByKey(key)).thenReturn(Optional.of(flag));
    service.setRule(
        new SetFlagRuleCommand(key, 1, FlagEnvironment.TEST, tenant, FlagState.ON, "Bật", actor));
    assertTrail(flag.id(), "RULE_SET", tenant, "Bật", null, Map.of("enabled", true));
  }

  private void assertTrail(
      UUID target,
      String action,
      UUID tenant,
      String reason,
      Map<String, Object> before,
      Map<String, Object> after) {
    ArgumentCaptor<AuditEntry> captured = ArgumentCaptor.forClass(AuditEntry.class);
    InOrder order = inOrder(log, audit);
    order.verify(log).record(any(), any(), any(), any(), any(), any(), any(), any(), any());
    order.verify(audit).append(captured.capture());
    AuditEntry entry = captured.getValue();
    assertThat(entry)
        .isEqualTo(
            new AuditEntry(
                entry.id(),
                now,
                AuditSource.FEATURE_FLAG,
                new AuditAction(action),
                actor,
                tenant,
                AuditTarget.of("FEATURE_FLAG", target),
                "test-correlation",
                reason,
                before,
                after));
  }
}
