package com.ems.teachmate.audit.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.audit.domain.exception.InvalidAuditEntryException;
import com.ems.teachmate.audit.domain.model.AuditAction;
import com.ems.teachmate.audit.domain.model.AuditEntry;
import com.ems.teachmate.audit.domain.model.AuditSource;
import com.ems.teachmate.audit.domain.model.AuditTarget;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AuditEntryTest {
  private final UUID id = UUID.randomUUID();
  private final UUID actor = UUID.randomUUID();
  private final UUID tenant = UUID.randomUUID();
  private final Instant at = Instant.parse("2026-11-25T01:02:03.123456789Z");
  private final AuditAction action = new AuditAction("TENANT_LOCKED");
  private final AuditTarget target = AuditTarget.of("WORKSPACE", tenant);

  private AuditEntry entry(
      String missing,
      String correlation,
      String reason,
      Map<String, Object> previous,
      Map<String, Object> next) {
    return new AuditEntry(
        "id".equals(missing) ? null : id,
        "occurredAt".equals(missing) ? null : at,
        "source".equals(missing) ? null : AuditSource.PLATFORM_ADMIN,
        "action".equals(missing) ? null : action,
        "actorId".equals(missing) ? null : actor,
        tenant,
        "target".equals(missing) ? null : target,
        "correlationId".equals(missing) ? null : correlation,
        reason,
        previous,
        "next".equals(missing) ? null : next);
  }

  private void invalid(String field, Runnable operation) {
    assertThatThrownBy(operation::run)
        .isInstanceOfSatisfying(
            InvalidAuditEntryException.class,
            exception -> {
              assertThat(exception.field()).isEqualTo(field);
              assertThat(exception.getMessage())
                  .isEqualTo("Bản ghi audit không hợp lệ: " + field + ".");
            });
  }

  @Test
  void createsCompleteEntryWithMicrosecondsAndOptionalNulls() {
    Map<String, Object> previous = Map.of("status", "ACTIVE");
    Map<String, Object> next = Map.of("status", "LOCKED", "permissions", List.of("READ"));
    AuditEntry result = entry("", "job-subscription-expiry-" + id, "  lý do  ", previous, next);
    assertThat(result)
        .isEqualTo(
            new AuditEntry(
                id,
                Instant.parse("2026-11-25T01:02:03.123456Z"),
                AuditSource.PLATFORM_ADMIN,
                action,
                actor,
                tenant,
                target,
                "job-subscription-expiry-" + id,
                "lý do",
                previous,
                next));
    AuditEntry optional =
        new AuditEntry(
            id,
            at,
            AuditSource.PLAN,
            action,
            actor,
            null,
            target,
            "request-1",
            null,
            null,
            Map.of());
    assertThat(optional.tenantId()).isNull();
    assertThat(optional.reason()).isNull();
    assertThat(optional.previous()).isNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "id",
        "occurredAt",
        "source",
        "action",
        "actorId",
        "target",
        "correlationId",
        "next"
      })
  void rejectsEachMissingRequiredField(String field) {
    invalid(field, () -> entry(field, "request-1", null, null, Map.of()));
  }

  @Test
  void validatesActionAndTargetBoundaries() {
    for (String value : new String[] {null, "tenant_locked", "AB", "1ABC", "A".repeat(65)}) {
      invalid("action", () -> new AuditAction(value));
    }
    assertThat(new AuditAction("A".repeat(64)).value()).hasSize(64);
    assertThat(action.value()).isEqualTo("TENANT_LOCKED");
    for (String type : new String[] {null, "workspace", "AB", "A".repeat(41)}) {
      invalid("target.type", () -> new AuditTarget(type, "id"));
    }
    for (String value : new String[] {null, "", "a b", "a\tb", "a\u00a0b", "a".repeat(65)}) {
      invalid("target.id", () -> new AuditTarget("WORKSPACE", value));
    }
    invalid("target.id", () -> AuditTarget.of("WORKSPACE", null));
    assertThat(target.id()).isEqualTo(tenant.toString());
    assertThat(new AuditTarget("A".repeat(40), "a".repeat(64)).id()).hasSize(64);
  }

  @Test
  void validatesCorrelationAndReasonBoundaries() {
    for (String value : List.of("", "a b", "a".repeat(129))) {
      invalid("correlationId", () -> entry("", value, null, null, Map.of()));
    }
    assertThat(entry("", "a".repeat(128), "x".repeat(500), null, Map.of()).reason()).hasSize(500);
    for (String value : List.of("   ", "x".repeat(501))) {
      invalid("reason", () -> entry("", "request-1", value, null, Map.of()));
    }
  }

  @Test
  void copiesBothMapsAndPreservesNullValues() {
    Map<String, Object> original = new LinkedHashMap<>();
    original.put("status", null);
    AuditEntry result = entry("", "request-1", null, original, original);
    original.put("status", "changed");
    assertThat(result.previous()).containsEntry("status", null);
    assertThat(result.next()).containsEntry("status", null);
    assertThatThrownBy(() -> result.previous().put("status", "changed"))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> result.next().put("status", "changed"))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "accessToken",
        "passwordHash",
        "clientSecret",
        "HASH",
        "PASSWORD",
        "TOKEN",
        "SECRET"
      })
  void rejectsSecretsInBothSnapshotsAtEveryDepth(String key) {
    Map<String, Object> secret = Map.of(key, "test-value");
    for (Map<String, Object> snapshot :
        List.<Map<String, Object>>of(
            secret,
            Map.of("nested", secret),
            Map.of("nested", List.of(Map.of("nested", List.of(secret)))))) {
      invalid("changes", () -> entry("", "request-1", null, snapshot, Map.of()));
      invalid("changes", () -> entry("", "request-1", null, null, snapshot));
    }
  }
}
