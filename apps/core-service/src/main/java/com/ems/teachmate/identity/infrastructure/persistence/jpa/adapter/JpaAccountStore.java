package com.ems.teachmate.identity.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.domain.exception.DuplicateAccountException;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.mapper.AccountMapper;
import com.ems.teachmate.identity.infrastructure.persistence.jpa.repository.JpaAccountRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaAccountStore implements AccountStore {
  private final JpaAccountRepository repository;
  private final AccountMapper mapper;

  @Override
  public Optional<Account> findByEmail(String email) {
    return repository.findByEmail(email).map(mapper::toDomain);
  }

  @Override
  public Optional<Account> findById(UUID id) {
    return repository.findById(id).map(mapper::toDomain);
  }

  @Override
  public Optional<Account> findByGoogleSubject(String subject) {
    return repository.findByGoogleSubject(subject).map(mapper::toDomain);
  }

  @Override
  public Account create(Account account) {
    try {
      return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(account)));
    } catch (DataIntegrityViolationException exception) {
      throw new DuplicateAccountException();
    }
  }

  @Override
  public Account save(Account account) {
    return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(account)));
  }
}
