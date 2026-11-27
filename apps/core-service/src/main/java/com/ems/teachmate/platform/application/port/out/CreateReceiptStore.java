package com.ems.teachmate.platform.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface CreateReceiptStore {
  record Scope(UUID tenantId, UUID actorId, String operation, String keyHash) {}

  record Receipt(String bodyHash, String response, Instant expiresAt) {}

  void lock(Scope scope);

  Optional<Receipt> find(Scope scope);

  void save(Scope scope, Receipt receipt);
}
