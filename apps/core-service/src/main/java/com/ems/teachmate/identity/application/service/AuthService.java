package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.command.CreateAuthorizationCodeCommand;
import com.ems.teachmate.identity.application.command.ExchangeAuthorizationCodeCommand;
import com.ems.teachmate.identity.application.command.GoogleLoginCommand;
import com.ems.teachmate.identity.application.command.LoginCommand;
import com.ems.teachmate.identity.application.command.RegisterAccountCommand;
import com.ems.teachmate.identity.application.port.in.AuthUseCase;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.AuthorizationCodeStore;
import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier;
import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier.VerifiedIdentity;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.PasswordHasher;
import com.ems.teachmate.identity.application.port.out.PortalRedirectPolicy;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.application.port.out.WorkspaceStore;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AuthorizationRedirect;
import com.ems.teachmate.identity.application.query.IssuedAuthSession;
import com.ems.teachmate.identity.domain.exception.DuplicateAccountException;
import com.ems.teachmate.identity.domain.exception.InvalidAuthorizationCodeException;
import com.ems.teachmate.identity.domain.exception.InvalidCredentialsException;
import com.ems.teachmate.identity.domain.exception.InvalidExternalIdentityException;
import com.ems.teachmate.identity.domain.exception.InvalidPasswordException;
import com.ems.teachmate.identity.domain.exception.PortalAccessDeniedException;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.identity.domain.model.AuthorizationCode;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.identity.domain.model.OnboardingIntent;
import com.ems.teachmate.identity.domain.model.WorkspaceProfile;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService implements AuthUseCase {
  private final AccountStore accounts;
  private final AuthorizationCodeStore authorizationCodes;
  private final MembershipStore memberships;
  private final WorkspaceStore workspaces;
  private final PasswordHasher passwords;
  private final RbacStore rbac;
  private final ExternalIdentityVerifier externalIdentities;
  private final PortalRedirectPolicy portalRedirects;
  private final SessionIssuer sessions;
  private final AccountViewAssembler accountViews;
  private final Clock clock;
  private final String dummyHash;

  public AuthService(
      AccountStore accounts,
      AuthorizationCodeStore authorizationCodes,
      MembershipStore memberships,
      WorkspaceStore workspaces,
      PasswordHasher passwords,
      RbacStore rbac,
      ExternalIdentityVerifier externalIdentities,
      PortalRedirectPolicy portalRedirects,
      SessionIssuer sessions,
      AccountViewAssembler accountViews,
      Clock clock) {
    this.accounts = accounts;
    this.authorizationCodes = authorizationCodes;
    this.memberships = memberships;
    this.workspaces = workspaces;
    this.passwords = passwords;
    this.rbac = rbac;
    this.externalIdentities = externalIdentities;
    this.portalRedirects = portalRedirects;
    this.sessions = sessions;
    this.accountViews = accountViews;
    this.clock = clock;
    this.dummyHash = passwords.hash(UUID.randomUUID().toString());
  }

  @Transactional
  @Override
  public IssuedAuthSession register(RegisterAccountCommand command) {
    String normalized = normalize(command.email());
    validatePassword(command.password());
    if (accounts.findByEmail(normalized).isPresent()) throw new DuplicateAccountException();
    return provision(normalized, passwords.hash(command.password()), null, command.intent());
  }

  @Transactional
  @Override
  public IssuedAuthSession login(LoginCommand command) {
    Optional<Account> account = accounts.findByEmail(normalize(command.email()));
    String hash =
        account.map(Account::passwordHash).filter(value -> value != null).orElse(dummyHash);
    boolean valid = passwords.matches(command.password(), hash);
    if (!valid || account.isEmpty() || account.get().status() != AccountStatus.ACTIVE)
      throw new InvalidCredentialsException();
    return session(account.get());
  }

  @Transactional
  @Override
  public IssuedAuthSession loginWithGoogle(GoogleLoginCommand command) {
    VerifiedIdentity identity = externalIdentities.verifyGoogle(command.credential());
    if (!identity.emailVerified()) throw new InvalidExternalIdentityException();
    Optional<Account> bySubject = accounts.findByGoogleSubject(identity.subject());
    if (bySubject.isPresent()) return session(requireActive(bySubject.get()));

    String email = normalize(identity.email());
    Optional<Account> existing = accounts.findByEmail(email);
    if (existing.isPresent()) {
      Account current = requireActive(existing.get());
      Instant now = clock.instant();
      return session(
          accounts.save(
              new Account(
                  current.id(),
                  current.email(),
                  current.displayName(),
                  current.passwordHash(),
                  identity.subject(),
                  current.avatarMediaId(),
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
        .map(accountViews::assemble)
        .orElseThrow(InvalidCredentialsException::new);
  }

  @Transactional
  @Override
  public AccountView updateDisplayName(UUID accountId, String displayName) {
    Account current =
        accounts
            .findById(accountId)
            .map(AuthService::requireActive)
            .orElseThrow(InvalidCredentialsException::new);
    Account updated =
        accounts.save(
            new Account(
                current.id(),
                current.email(),
                displayName.strip(),
                current.passwordHash(),
                current.googleSubject(),
                current.avatarMediaId(),
                current.status(),
                current.createdAt(),
                clock.instant()));
    return accountViews.assemble(updated);
  }

  @Transactional
  @Override
  public AccountView updateAvatar(UUID accountId, UUID mediaId) {
    Account current =
        accounts
            .findById(accountId)
            .map(AuthService::requireActive)
            .orElseThrow(InvalidCredentialsException::new);
    Account updated =
        accounts.save(
            new Account(
                current.id(),
                current.email(),
                current.displayName(),
                current.passwordHash(),
                current.googleSubject(),
                mediaId,
                current.status(),
                current.createdAt(),
                clock.instant()));
    return accountViews.assemble(updated);
  }

  @Transactional
  @Override
  public AuthorizationRedirect createAuthorizationCode(CreateAuthorizationCodeCommand command) {
    if (!portalRedirects.allows(command.portal(), command.redirectUri()))
      throw new PortalAccessDeniedException();
    List<Membership> activeMemberships = memberships.findActiveByAccountId(command.accountId());
    if (activeMemberships.stream()
        .noneMatch(value -> rbac.roleAllowsPortal(value.role(), command.portal())))
      throw new PortalAccessDeniedException();
    String rawCode = OpaqueTokens.generate();
    Instant now = clock.instant();
    authorizationCodes.create(
        new AuthorizationCode(
            UUID.randomUUID(),
            OpaqueTokens.hash(rawCode),
            command.accountId(),
            command.portal(),
            command.redirectUri(),
            now.plusSeconds(60),
            now));
    return new AuthorizationRedirect(command.redirectUri() + "?code=" + rawCode);
  }

  @Transactional
  @Override
  public IssuedAuthSession exchangeAuthorizationCode(ExchangeAuthorizationCodeCommand command) {
    AuthorizationCode code =
        authorizationCodes
            .consume(OpaqueTokens.hash(command.code()), command.redirectUri(), clock.instant())
            .orElseThrow(InvalidAuthorizationCodeException::new);
    Account account =
        accounts
            .findById(code.accountId())
            .map(AuthService::requireActive)
            .orElseThrow(InvalidAuthorizationCodeException::new);
    return session(account);
  }

  private IssuedAuthSession provision(
      String email, String passwordHash, String googleSubject, OnboardingIntent intent) {
    Instant now = clock.instant();
    Account account =
        accounts.create(
            new Account(
                UUID.randomUUID(),
                email,
                null,
                passwordHash,
                googleSubject,
                null,
                AccountStatus.ACTIVE,
                now,
                now));
    WorkspaceProfile workspace =
        workspaces.create(
            new WorkspaceProfile(
                UUID.randomUUID(), "Không gian cá nhân", WorkspaceType.PERSONAL, now));
    memberships.create(
        new Membership(
            UUID.randomUUID(),
            account.id(),
            workspace.id(),
            intent.initialRoleCode(),
            MembershipStatus.ACTIVE,
            now));
    return session(account);
  }

  private IssuedAuthSession session(Account account) {
    return sessions.start(account);
  }

  private static Account requireActive(Account account) {
    if (account.status() != AccountStatus.ACTIVE) throw new InvalidCredentialsException();
    return account;
  }

  private static String normalize(String email) {
    return email.trim().toLowerCase(Locale.ROOT);
  }

  private static void validatePassword(String password) {
    int bytes = password.getBytes(StandardCharsets.UTF_8).length;
    if (password.length() < 12 || bytes > 72) throw new InvalidPasswordException();
  }
}
