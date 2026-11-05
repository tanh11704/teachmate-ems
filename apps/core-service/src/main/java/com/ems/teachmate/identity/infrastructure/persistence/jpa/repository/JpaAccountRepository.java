package com.ems.teachmate.identity.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.identity.infrastructure.persistence.jpa.entity.AccountEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaAccountRepository extends JpaRepository<AccountEntity, UUID> {
  List<AccountEntity> findAllByEmailIn(java.util.Collection<String> emails);

  Optional<AccountEntity> findByEmail(String email);

  Optional<AccountEntity> findByGoogleSubject(String subject);

  List<AccountEntity> findTop20ByEmailContainingIgnoreCaseOrderByEmail(String email);
}
