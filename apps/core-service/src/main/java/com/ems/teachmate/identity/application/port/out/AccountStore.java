package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.Account;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountStore {
  /**
   * Serialize identity changes for this normalized email, including an absent account. Call before
   * writes.
   */
  void lockEmail(String email);

  Optional<Account> findByEmail(String email);

  Optional<Account> findByGoogleSubject(String subject);

  Optional<Account> findById(java.util.UUID id);

  List<Account> findAllById(Collection<UUID> ids);

  List<Account> findAllByEmailIn(Collection<String> emails);

  Account create(Account account);

  Account save(Account account);
}
