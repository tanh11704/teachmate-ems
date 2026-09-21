package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AuthorizationCodeEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface JpaAuthorizationCodeRepository
    extends JpaRepository<AuthorizationCodeEntity, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<AuthorizationCodeEntity> findByCodeHash(String codeHash);
}
