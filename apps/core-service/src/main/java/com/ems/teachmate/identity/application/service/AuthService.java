package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.command.GoogleLoginCommand;
import com.ems.teachmate.identity.application.command.LoginCommand;
import com.ems.teachmate.identity.application.command.RegisterAccountCommand;
import com.ems.teachmate.identity.application.port.in.AuthUseCase;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier;
import com.ems.teachmate.identity.application.port.out.PasswordHasher;
import com.ems.teachmate.identity.application.port.out.TokenIssuer;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AuthSession;
import com.ems.teachmate.identity.domain.exception.DuplicateAccountException;
import com.ems.teachmate.identity.domain.exception.InvalidCredentialsException;
import com.ems.teachmate.identity.domain.exception.InvalidExternalIdentityException;
import com.ems.teachmate.identity.domain.exception.InvalidPasswordException;
import com.ems.teachmate.identity.domain.model.Account;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService implements AuthUseCase {
  private final AccountStore accounts;
  private final PasswordHasher passwords;
  private final TokenIssuer tokens;
  private final ExternalIdentityVerifier externalIdentities;
  private final String dummyHash;

  public AuthService(
      AccountStore accounts,
      PasswordHasher passwords,
      TokenIssuer tokens,
      ExternalIdentityVerifier externalIdentities) {
    this.accounts = accounts;
    this.passwords = passwords;
    this.tokens = tokens;
    this.externalIdentities = externalIdentities;
    this.dummyHash = passwords.hash(UUID.randomUUID().toString());
  }

  @Transactional
  @Override
  public AuthSession register(RegisterAccountCommand command) {
    var normalized = normalize(command.email());
    validatePassword(command.password());
    if (accounts.findByEmail(normalized).isPresent()) throw new DuplicateAccountException();
    var account =
        accounts.create(
            new Account(
                UUID.randomUUID(),
                normalized,
                passwords.hash(command.password()),
                command.workspace(),
                null));
    return session(account);
  }

  @Transactional(readOnly = true)
  @Override
  public AuthSession login(LoginCommand command) {
    var account = accounts.findByEmail(normalize(command.email()));
    var hash = account.map(Account::passwordHash).filter(value -> value != null).orElse(dummyHash);
    var valid = passwords.matches(command.password(), hash);
    if (!valid || account.isEmpty() || account.get().workspace() != command.workspace())
      throw new InvalidCredentialsException();
    return session(account.get());
  }

  @Transactional
  @Override
  public AuthSession loginWithGoogle(GoogleLoginCommand command) {
    var identity = externalIdentities.verifyGoogle(command.credential());
    if (!identity.emailVerified()) throw new InvalidExternalIdentityException();
    var bySubject = accounts.findByGoogleSubject(identity.subject());
    if (bySubject.isPresent()) {
      if (bySubject.get().workspace() != command.workspace())
        throw new InvalidCredentialsException();
      return session(bySubject.get());
    }
    var email = normalize(identity.email());
    var account = accounts.findByEmail(email);
    if (account.isPresent()) {
      if (account.get().workspace() != command.workspace()) throw new InvalidCredentialsException();
      var current = account.get();
      return session(
          accounts.save(
              new Account(
                  current.id(),
                  current.email(),
                  current.passwordHash(),
                  current.workspace(),
                  identity.subject())));
    }
    return session(
        accounts.create(
            new Account(UUID.randomUUID(), email, null, command.workspace(), identity.subject())));
  }

  @Transactional(readOnly = true)
  @Override
  public AccountView getCurrentAccount(UUID accountId) {
    return accounts
        .findById(accountId)
        .map(AccountView::from)
        .orElseThrow(InvalidCredentialsException::new);
  }

  private AuthSession session(Account account) {
    var token = tokens.issue(account);
    return new AuthSession(token.value(), token.expiresAt(), AccountView.from(account));
  }

  private static String normalize(String email) {
    return email.trim().toLowerCase(Locale.ROOT);
  }

  private static void validatePassword(String password) {
    int bytes = password.getBytes(StandardCharsets.UTF_8).length;
    if (password.length() < 12 || bytes > 72) throw new InvalidPasswordException();
  }
}
