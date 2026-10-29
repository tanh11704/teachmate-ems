package com.ems.teachmate.identity.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.identity.application.port.out.AccountMailDispatchStore;
import com.ems.teachmate.identity.domain.model.AccountMailKind;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AccountMailDispatchEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaAccountMailDispatchRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaAccountMailDispatchStore implements AccountMailDispatchStore {
  private final JpaAccountMailDispatchRepository repository;

  public void record(UUID accountId, AccountMailKind kind, Instant at) {
    AccountMailDispatchEntity entity = new AccountMailDispatchEntity();
    entity.setId(UUID.randomUUID());
    entity.setAccountId(accountId);
    entity.setKind(kind);
    entity.setCreatedAt(at);
    repository.saveAndFlush(entity);
  }

  public long countSince(UUID id, AccountMailKind kind, Instant since) {
    return repository.countByAccountIdAndKindAndCreatedAtAfter(id, kind, since);
  }

  public Optional<Instant> latest(UUID id, AccountMailKind kind) {
    return repository
        .findFirstByAccountIdAndKindOrderByCreatedAtDesc(id, kind)
        .map(AccountMailDispatchEntity::getCreatedAt);
  }
}
