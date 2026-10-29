package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.RefreshToken;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenStore {
  RefreshToken save(RefreshToken token);

  Optional<RefreshToken> findByHashForUpdate(String tokenHash);

  void markRotated(UUID tokenId, Instant usedAt, UUID replacementId);

  void revokeAllForAccount(UUID accountId, Instant revokedAt);

  void revokeFamily(UUID familyId, Instant revokedAt);

  boolean isSessionActive(UUID familyId, UUID accountId);
}
