package com.ems.teachmate.tenancy.domain;

import java.util.UUID;

public record TenantContext(UUID tenantId, UUID accountId, String correlationId) {
  public TenantContext {
    if (tenantId == null || accountId == null)
      throw new IllegalArgumentException("Tenant context không hợp lệ.");
  }
}
