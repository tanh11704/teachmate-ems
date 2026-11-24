package com.ems.teachmate.identity.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.identity.application.port.out.RefreshTokenStore;
import com.ems.teachmate.identity.domain.exception.RefreshTokenConcurrencyException;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.identity.domain.model.RefreshToken;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper.RefreshTokenMapper;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaRefreshTokenRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaRefreshTokenStore implements RefreshTokenStore {
  private final JpaRefreshTokenRepository repository;
  private final RefreshTokenMapper mapper;

  @Override
  public RefreshToken save(RefreshToken token) {
    return mapper.toDomain(repository.save(mapper.toEntity(token)));
  }

  @Override
  public Optional<UUID> findAccountIdByHash(String tokenHash) {
    return repository.findAccountIdByTokenHash(tokenHash);
  }

  @Override
  public Optional<RefreshToken> findByHashForUpdate(String tokenHash) {
    return repository.findByTokenHash(tokenHash).map(mapper::toDomain);
  }

  @Override
  public void markRotated(UUID tokenId, Instant usedAt, UUID replacementId) {
    if (repository.markRotated(tokenId, usedAt, replacementId) != 1)
      throw new RefreshTokenConcurrencyException();
  }

  @Override
  public void revokeAllForAccount(UUID accountId, Instant revokedAt) {
    repository.revokeAllForAccount(accountId, revokedAt);
  }

  @Override
  public void revokeFamily(UUID familyId, Instant revokedAt) {
    repository.revokeFamily(familyId, revokedAt);
  }

  @Override
  public boolean isSessionActive(UUID familyId, UUID accountId) {
    return repository.isSessionActive(familyId, accountId, AccountStatus.ACTIVE);
  }
}
