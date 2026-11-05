package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.EmailVerificationEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface JpaEmailVerificationRepository
    extends JpaRepository<EmailVerificationEntity, UUID> {
  Optional<EmailVerificationEntity> findByTokenHash(String hash);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT v FROM EmailVerificationEntity v WHERE v.tokenHash = :hash")
  Optional<EmailVerificationEntity> findLocked(String hash);

  Optional<EmailVerificationEntity> findFirstByAccountIdOrderByCreatedAtDesc(UUID accountId);

  @Modifying
  @Query(
      "UPDATE EmailVerificationEntity v SET v.consumedAt = :now WHERE v.accountId = :accountId AND v.consumedAt IS NULL")
  void consumeAll(UUID accountId, Instant now);
}
