package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.RefreshTokenEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface JpaRefreshTokenRepository extends JpaRepository<RefreshTokenEntity, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

  @Modifying
  @Query(
      """
      UPDATE RefreshTokenEntity token SET token.usedAt = :usedAt, token.replacedBy = :replacementId
      WHERE token.id = :tokenId AND token.usedAt IS NULL AND token.revokedAt IS NULL
      """)
  int markRotated(UUID tokenId, Instant usedAt, UUID replacementId);

  @Modifying
  @Query(
      """
      UPDATE RefreshTokenEntity token SET token.revokedAt = :revokedAt
      WHERE token.familyId = :familyId AND token.revokedAt IS NULL
      """)
  void revokeFamily(UUID familyId, Instant revokedAt);
}
