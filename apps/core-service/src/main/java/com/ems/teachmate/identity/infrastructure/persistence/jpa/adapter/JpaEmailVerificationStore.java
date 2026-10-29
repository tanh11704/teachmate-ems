package com.ems.teachmate.identity.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.identity.application.port.out.EmailVerificationStore;
import com.ems.teachmate.identity.domain.model.EmailVerification;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper.EmailVerificationMapper;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaEmailVerificationRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaEmailVerificationStore implements EmailVerificationStore {
  private final JpaEmailVerificationRepository repository;
  private final EmailVerificationMapper mapper;

  public void create(EmailVerification v) {
    repository.saveAndFlush(mapper.toEntity(v));
  }

  public Optional<EmailVerification> findByTokenHash(String hash) {
    return repository.findByTokenHash(hash).map(mapper::toDomain);
  }

  public Optional<EmailVerification> findByTokenHashForUpdate(String hash) {
    return repository.findLocked(hash).map(mapper::toDomain);
  }

  public Optional<EmailVerification> findLatestByAccountId(UUID id) {
    return repository.findFirstByAccountIdOrderByCreatedAtDesc(id).map(mapper::toDomain);
  }

  public void consumeAllForAccount(UUID id, Instant now) {
    repository.consumeAll(id, now);
  }
}
