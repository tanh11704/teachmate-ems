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

  Optional<Account> findById(UUID id);

  /** Read the latest account under a write lock before replacing its fields. */
  Optional<Account> findByIdForUpdate(UUID id);

  /**
   * Lock the account row FOR SHARE. Session rotation takes this before locking refresh tokens so it
   * uses the same account-then-token order as administrative account locks.
   */
  void lockForSessionRotation(UUID id);

  List<Account> findAllById(Collection<UUID> ids);

  List<Account> findAllByEmailIn(Collection<String> emails);

  Account create(Account account);

  Account save(Account account);
}
