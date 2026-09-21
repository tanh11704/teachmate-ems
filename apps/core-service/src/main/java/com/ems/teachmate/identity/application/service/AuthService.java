package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.command.GoogleLoginCommand;
import com.ems.teachmate.identity.application.command.LoginCommand;
import com.ems.teachmate.identity.application.command.RegisterAccountCommand;
import com.ems.teachmate.identity.application.port.in.AuthUseCase;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.PasswordHasher;
import com.ems.teachmate.identity.application.port.out.TokenIssuer;
import com.ems.teachmate.identity.application.port.out.WorkspaceStore;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AccountView.MembershipView;
import com.ems.teachmate.identity.application.query.AuthSession;
import com.ems.teachmate.identity.domain.exception.DuplicateAccountException;
import com.ems.teachmate.identity.domain.exception.InvalidCredentialsException;
import com.ems.teachmate.identity.domain.exception.InvalidExternalIdentityException;
import com.ems.teachmate.identity.domain.exception.InvalidPasswordException;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.identity.domain.model.OnboardingIntent;
import com.ems.teachmate.identity.domain.model.WorkspaceProfile;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService implements AuthUseCase {
  private final AccountStore accounts;
  private final MembershipStore memberships;
  private final WorkspaceStore workspaces;
  private final PasswordHasher passwords;
  private final TokenIssuer tokens;
  private final ExternalIdentityVerifier externalIdentities;
  private final String dummyHash;

  public AuthService(
      AccountStore accounts,
      MembershipStore memberships,
      WorkspaceStore workspaces,
      PasswordHasher passwords,
      TokenIssuer tokens,
      ExternalIdentityVerifier externalIdentities) {
    this.accounts = accounts;
    this.memberships = memberships;
    this.workspaces = workspaces;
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
    return provision(normalized, passwords.hash(command.password()), null, command.intent());
  }

  @Transactional(readOnly = true)
  @Override
  public AuthSession login(LoginCommand command) {
    var account = accounts.findByEmail(normalize(command.email()));
    var hash = account.map(Account::passwordHash).filter(value -> value != null).orElse(dummyHash);
    var valid = passwords.matches(command.password(), hash);
    if (!valid || account.isEmpty() || account.get().status() != AccountStatus.ACTIVE)
      throw new InvalidCredentialsException();
    return session(account.get());
  }

  @Transactional
  @Override
  public AuthSession loginWithGoogle(GoogleLoginCommand command) {
    var identity = externalIdentities.verifyGoogle(command.credential());
    if (!identity.emailVerified()) throw new InvalidExternalIdentityException();
    var bySubject = accounts.findByGoogleSubject(identity.subject());
    if (bySubject.isPresent()) return session(requireActive(bySubject.get()));

    var email = normalize(identity.email());
    var existing = accounts.findByEmail(email);
    if (existing.isPresent()) {
      var current = requireActive(existing.get());
      var now = Clock.systemUTC().instant();
      return session(
          accounts.save(
              new Account(
                  current.id(),
                  current.email(),
                  current.passwordHash(),
                  identity.subject(),
                  current.status(),
                  current.createdAt(),
                  now)));
    }
    return provision(email, null, identity.subject(), command.intent());
  }

  @Transactional(readOnly = true)
  @Override
  public AccountView getCurrentAccount(UUID accountId) {
    return accounts
        .findById(accountId)
        .map(this::accountView)
        .orElseThrow(InvalidCredentialsException::new);
  }

  private AuthSession provision(
      String email, String passwordHash, String googleSubject, OnboardingIntent intent) {
    Instant now = Clock.systemUTC().instant();
    var account =
        accounts.create(
            new Account(
                UUID.randomUUID(),
                email,
                passwordHash,
                googleSubject,
                AccountStatus.ACTIVE,
                now,
                now));
    var workspace =
        workspaces.create(
            new WorkspaceProfile(
                UUID.randomUUID(), "Không gian cá nhân", WorkspaceType.PERSONAL, now));
    memberships.create(
        new Membership(
            UUID.randomUUID(),
            account.id(),
            workspace.id(),
            intent.initialRole(),
            MembershipStatus.ACTIVE,
            now));
    return session(account);
  }

  private AuthSession session(Account account) {
    var activeMemberships = memberships.findActiveByAccountId(account.id());
    var token = tokens.issue(account, activeMemberships);
    return new AuthSession(
        token.value(), token.expiresAt(), accountView(account, activeMemberships));
  }

  private static Account requireActive(Account account) {
    if (account.status() != AccountStatus.ACTIVE) throw new InvalidCredentialsException();
    return account;
  }

  private AccountView accountView(Account account) {
    return accountView(account, memberships.findActiveByAccountId(account.id()));
  }

  private AccountView accountView(Account account, List<Membership> activeMemberships) {
    var workspaceById =
        workspaces.findByIds(activeMemberships.stream().map(Membership::workspaceId).toList());
    var views =
        activeMemberships.stream()
            .collect(
                java.util.stream.Collectors.groupingBy(
                    Membership::workspaceId,
                    java.util.LinkedHashMap::new,
                    java.util.stream.Collectors.mapping(
                        Membership::role,
                        java.util.stream.Collectors.toCollection(LinkedHashSet::new))))
            .entrySet()
            .stream()
            .map(
                entry ->
                    new MembershipView(
                        entry.getKey(), workspaceById.get(entry.getKey()).name(), entry.getValue()))
            .toList();
    return AccountView.from(account, views);
  }

  private static String normalize(String email) {
    return email.trim().toLowerCase(Locale.ROOT);
  }

  private static void validatePassword(String password) {
    int bytes = password.getBytes(StandardCharsets.UTF_8).length;
    if (password.length() < 12 || bytes > 72) throw new InvalidPasswordException();
  }
}
