package com.ems.teachmate.platform.application.port.in;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.function.Supplier;

public interface IdempotentCreateUseCase {
  String execute(
      TenantContext tenant,
      String operation,
      String key,
      String bodyHash,
      String permission,
      Supplier<String> create);
}
