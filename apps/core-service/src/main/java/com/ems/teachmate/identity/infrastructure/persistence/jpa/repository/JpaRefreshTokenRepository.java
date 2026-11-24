package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.domain.model.AccountStatus;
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
  @Query("SELECT token.accountId FROM RefreshTokenEntity token WHERE token.tokenHash = :tokenHash")
  Optional<UUID> findAccountIdByTokenHash(String tokenHash);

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

  @Modifying
  @Query(
      "UPDATE RefreshTokenEntity token SET token.revokedAt = :revokedAt WHERE token.accountId = :accountId AND token.revokedAt IS NULL")
  void revokeAllForAccount(UUID accountId, Instant revokedAt);

  @Query(
      """
      SELECT CASE WHEN COUNT(token) > 0 THEN true ELSE false END
      FROM RefreshTokenEntity token, AccountEntity account
      WHERE account.id = token.accountId AND token.familyId = :familyId
        AND token.accountId = :accountId AND token.revokedAt IS NULL AND account.status = :status
      """)
  boolean isSessionActive(UUID familyId, UUID accountId, AccountStatus status);
}
