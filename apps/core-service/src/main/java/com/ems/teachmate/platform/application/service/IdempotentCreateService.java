package com.ems.teachmate.platform.application.service;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.platform.application.port.in.IdempotentCreateUseCase;
import com.ems.teachmate.platform.application.port.out.CreateReceiptStore;
import com.ems.teachmate.platform.application.port.out.CreateReceiptStore.Receipt;
import com.ems.teachmate.platform.application.port.out.CreateReceiptStore.Scope;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdempotentCreateService implements IdempotentCreateUseCase {
  private final CreateReceiptStore store;
  private final Clock clock;
  private final RbacStore rbac;

  @Autowired
  public IdempotentCreateService(CreateReceiptStore store, RbacStore rbac) {
    this(store, rbac, Clock.systemUTC());
  }

  IdempotentCreateService(CreateReceiptStore store, RbacStore rbac, Clock clock) {
    this.store = store;
    this.rbac = rbac;
    this.clock = clock;
  }

  @Override
  @Transactional
  public String execute(
      TenantContext tenant,
      String operation,
      String key,
      String bodyHash,
      String permission,
      Supplier<String> create) {
    if (key == null || key.isBlank() || key.length() > 255) throw new IdempotencyException(false);
    Scope scope =
        new Scope(tenant.tenantId(), tenant.accountId(), operation, RequestHash.sha256(key));
    store.lock(scope);
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission))
      throw new AccessDeniedException("Bạn không có quyền thực hiện thao tác này.");
    Optional<Receipt> prior = store.find(scope);
    if (prior.isPresent() && prior.get().expiresAt().isAfter(clock.instant())) {
      if (!prior.get().bodyHash().equals(bodyHash)) throw new IdempotencyException(true);
      return prior.get().response();
    }
    String response = create.get();
    store.save(scope, new Receipt(bodyHash, response, clock.instant().plus(Duration.ofHours(24))));
    return response;
  }
}
