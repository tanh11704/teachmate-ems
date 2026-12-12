package com.ems.teachmate.consent.application.port.out;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.Optional;
import java.util.UUID;

public interface ConsentRequestStore {
  record Receipt(String payloadHash, UUID responseId) {}

  void lockGrantKey(TenantContext actor, String key);

  Optional<Receipt> findGrant(TenantContext actor, String key);

  void saveGrant(TenantContext actor, String key, Receipt receipt);
}
