package com.ems.teachmate.identity.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.identity.application.port.out.AuthorizationCodeStore;
import com.ems.teachmate.identity.domain.model.AuthorizationCode;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AuthorizationCodeEntity;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper.AuthorizationCodeMapper;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaAuthorizationCodeRepository;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaAuthorizationCodeStore implements AuthorizationCodeStore {
  private final JpaAuthorizationCodeRepository repository;
  private final AuthorizationCodeMapper mapper;

  @Override
  public void create(AuthorizationCode code) {
    repository.saveAndFlush(mapper.toEntity(code));
  }

  @Override
  public Optional<AuthorizationCode> consume(String codeHash, String redirectUri, Instant now) {
    AuthorizationCodeEntity entity = repository.findByCodeHash(codeHash).orElse(null);
    if (entity == null) return Optional.empty();
    repository.delete(entity);
    repository.flush();
    AuthorizationCode code = mapper.toDomain(entity);
    if (!code.redirectUri().equals(redirectUri) || !code.expiresAt().isAfter(now))
      return Optional.empty();
    return Optional.of(code);
  }
}
