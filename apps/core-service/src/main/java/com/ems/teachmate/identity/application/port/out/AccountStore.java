package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.Account;
import java.util.Optional;

public interface AccountStore {
  Optional<Account> findByEmail(String email);

  Optional<Account> findByGoogleSubject(String subject);

  Optional<Account> findById(java.util.UUID id);

  Account create(Account account);

  Account save(Account account);
}
