package com.ems.teachmate.platform.application.service;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.platform.application.port.out.CreateReceiptStore;
import com.ems.teachmate.platform.application.port.out.CreateReceiptStore.Receipt;
import com.ems.teachmate.platform.application.port.out.CreateReceiptStore.Scope;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class IdempotentCreateServiceTests {
  private boolean authorized = true;
  private final Map<Scope, Receipt> receipts = new HashMap<>();
  private final CreateReceiptStore store =
      new CreateReceiptStore() {
        public void lock(Scope scope) {}

        public Optional<Receipt> find(Scope scope) {
          return Optional.ofNullable(receipts.get(scope));
        }

        public void save(Scope scope, Receipt receipt) {
          receipts.put(scope, receipt);
        }
      };
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final Instant now = Instant.parse("2026-11-27T00:00:00Z");

  private IdempotentCreateService at(Instant instant) {
    return new IdempotentCreateService(store, allowed(), Clock.fixed(instant, ZoneOffset.UTC));
  }

  private com.ems.teachmate.identity.application.port.out.RbacStore allowed() {
    return (com.ems.teachmate.identity.application.port.out.RbacStore)
        java.lang.reflect.Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] {com.ems.teachmate.identity.application.port.out.RbacStore.class},
            (proxy, method, args) -> {
              if (method.getName().equals("hasEffectivePermission")) return authorized;
              throw new AssertionError("Unexpected access-store call: " + method.getName());
            });
  }

  @Test
  void replaysWithoutCallingCreateAndRejectsReuse() {
    AtomicInteger calls = new AtomicInteger();
    IdempotentCreateService service = at(now);
    assertThat(
            service.execute(
                tenant,
                "classroom.create",
                "key",
                "hash",
                "CREATE",
                () -> "response-" + calls.incrementAndGet()))
        .isEqualTo("response-1");
    assertThat(
            service.execute(
                tenant,
                "classroom.create",
                "key",
                "hash",
                "CREATE",
                () -> "response-" + calls.incrementAndGet()))
        .isEqualTo("response-1");
    assertThat(calls).hasValue(1);
    assertThatThrownBy(
            () ->
                service.execute(
                    tenant, "classroom.create", "key", "other", "CREATE", () -> "unexpected"))
        .isInstanceOf(IdempotencyException.class)
        .extracting("reused")
        .isEqualTo(true);
    assertThat(receipts.values().iterator().next().expiresAt())
        .isEqualTo(now.plus(Duration.ofHours(24)));
    assertThat(receipts.keySet().iterator().next().keyHash()).hasSize(64).isNotEqualTo("key");
  }

  @Test
  void expiryIsExactly24HoursAndDoesNotSlideOnReplay() {
    at(now).execute(tenant, "create", "key", "one", "CREATE", () -> "old");
    assertThat(
            at(now.plusSeconds(86399))
                .execute(tenant, "create", "key", "one", "CREATE", () -> "unexpected"))
        .isEqualTo("old");
    assertThat(
            at(now.plusSeconds(86400))
                .execute(tenant, "create", "key", "two", "CREATE", () -> "new"))
        .isEqualTo("new");
    assertThat(receipts.values().iterator().next().expiresAt()).isEqualTo(now.plusSeconds(172800));
  }

  @Test
  void actorTenantAndOperationAreIndependent() {
    IdempotentCreateService service = at(now);
    service.execute(tenant, "one", "key", "body", "CREATE", () -> "1");
    service.execute(tenant, "two", "key", "body", "CREATE", () -> "2");
    service.execute(
        new TenantContext(tenant.tenantId(), UUID.randomUUID(), "test"),
        "one",
        "key",
        "body",
        "CREATE",
        () -> "3");
    service.execute(
        new TenantContext(UUID.randomUUID(), tenant.accountId(), "test"),
        "one",
        "key",
        "body",
        "CREATE",
        () -> "4");
    assertThat(receipts).hasSize(4);
  }

  @Test
  void failureAndInvalidKeyDoNotLeaveAReceipt() {
    for (String key : List.of("", " ", "x".repeat(256))) {
      assertThatThrownBy(() -> at(now).execute(tenant, "one", key, "body", "CREATE", () -> "no"))
          .isInstanceOf(IdempotencyException.class);
    }
    assertThatThrownBy(
            () ->
                at(now)
                    .execute(
                        tenant,
                        "one",
                        "key",
                        "body",
                        "CREATE",
                        () -> {
                          throw new IllegalArgumentException("test failure");
                        }))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(receipts).isEmpty();
    assertThat(at(now).execute(tenant, "one", "key", "body", "CREATE", () -> "retry"))
        .isEqualTo("retry");
  }

  @Test
  void revokedPermissionCannotReplayAReceipt() {
    IdempotentCreateService service = at(now);
    service.execute(tenant, "create", "key", "body", "CREATE", () -> "old");
    authorized = false;
    assertThatThrownBy(
            () -> service.execute(tenant, "create", "key", "body", "CREATE", () -> "unexpected"))
        .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    assertThat(receipts).hasSize(1);
  }
}
