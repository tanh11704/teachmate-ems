package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.domain.model.AccountMailKind;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AccountMailDispatchEntity;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaAccountMailDispatchRepository
    extends JpaRepository<AccountMailDispatchEntity, UUID> {
  long countByAccountIdAndKindAndCreatedAtAfter(
      UUID accountId, AccountMailKind kind, Instant since);

  Optional<AccountMailDispatchEntity> findFirstByAccountIdAndKindOrderByCreatedAtDesc(
      UUID accountId, AccountMailKind kind);
}
