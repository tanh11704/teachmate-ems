package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.command.ConfirmEmailCommand;
import com.ems.teachmate.identity.application.command.CreateAuthorizationCodeCommand;
import com.ems.teachmate.identity.application.command.ExchangeAuthorizationCodeCommand;
import com.ems.teachmate.identity.application.command.GoogleLoginCommand;
import com.ems.teachmate.identity.application.command.LoginCommand;
import com.ems.teachmate.identity.application.command.RegisterAccountCommand;
import com.ems.teachmate.identity.application.port.in.AuthUseCase;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.AuthorizationCodeStore;
import com.ems.teachmate.identity.application.port.out.EmailVerificationStore;
import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier;
import com.ems.teachmate.identity.application.port.out.ExternalIdentityVerifier.VerifiedIdentity;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.PasswordHasher;
import com.ems.teachmate.identity.application.port.out.PortalRedirectPolicy;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.application.port.out.RefreshTokenStore;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AuthorizationRedirect;
import com.ems.teachmate.identity.application.query.IssuedAuthSession;
import com.ems.teachmate.identity.domain.exception.EmailVerificationRequiredException;
import com.ems.teachmate.identity.domain.exception.InvalidAuthorizationCodeException;
import com.ems.teachmate.identity.domain.exception.InvalidCredentialsException;
import com.ems.teachmate.identity.domain.exception.InvalidExternalIdentityException;
import com.ems.teachmate.identity.domain.exception.PortalAccessDeniedException;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.identity.domain.model.AuthorizationCode;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.OnboardingIntent;
import com.ems.teachmate.identity.domain.model.Portal;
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
  private final AccountProvisioner provisioner;
  private final EmailVerificationService emailVerification;
  private final EmailVerificationStore verifications;
  private final RefreshTokenStore refreshTokens;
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
      AccountProvisioner provisioner,
      EmailVerificationService emailVerification,
      EmailVerificationStore verifications,
      RefreshTokenStore refreshTokens,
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
    this.provisioner = provisioner;
    this.emailVerification = emailVerification;
    this.verifications = verifications;
    this.refreshTokens = refreshTokens;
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
  public void register(RegisterAccountCommand command) {
    emailVerification.register(command);
  }

  @Transactional
  @Override
  public IssuedAuthSession confirmEmail(ConfirmEmailCommand command) {
    return emailVerification.confirmEmail(command);
  }

  @Transactional
  @Override
  public void resendVerification(String email) {
    emailVerification.resendVerification(email);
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
    String email = normalize(identity.email());
    accounts.lockEmail(email);
    Optional<Account> bySubject = accounts.findByGoogleSubject(identity.subject());
    if (bySubject.isPresent()) return session(requireActive(bySubject.get()));

    Optional<Account> existing = accounts.findByEmail(email);
    if (existing.isPresent()) {
      Account current =
          accounts
              .findByIdForUpdate(existing.get().id())
              .orElseThrow(InvalidCredentialsException::new);
      Instant now = clock.instant();
      if (current.status() == AccountStatus.SUSPENDED || current.status() == AccountStatus.DISABLED)
        throw new InvalidCredentialsException();
      if (current.status() == AccountStatus.ACTIVE
          && current.emailVerifiedAt() == null
          && current.passwordHash() != null) throw new EmailVerificationRequiredException();
      boolean pending = current.status() == AccountStatus.PENDING_VERIFICATION;
      Account linked =
          accounts.save(
              new Account(
                  current.id(),
                  current.email(),
                  current.displayName(),
                  pending ? null : current.passwordHash(),
                  identity.subject(),
                  current.avatarMediaId(),
                  AccountStatus.ACTIVE,
                  current.emailVerifiedAt() == null ? now : current.emailVerifiedAt(),
                  current.createdAt(),
                  now));
      if (pending) {
        verifications.consumeAllForAccount(current.id(), now);
        refreshTokens.revokeAllForAccount(current.id(), now);
        provisioner.provisionPersonalWorkspace(linked, command.intent());
      }
      return session(linked);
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
            .findByIdForUpdate(accountId)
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
                current.emailVerifiedAt(),
                current.createdAt(),
                clock.instant()));
    return accountViews.assemble(updated);
  }

  @Transactional
  @Override
  public AccountView updateAvatar(UUID accountId, UUID mediaId) {
    Account current =
        accounts
            .findByIdForUpdate(accountId)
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
                current.emailVerifiedAt(),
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
            .noneMatch(value -> rbac.roleAllowsPortal(value.role(), command.portal()))
        && !(command.portal() == Portal.ADMIN
            && accountViews.hasPackAuthorPortal(command.accountId(), activeMemberships)))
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
                now,
                now));
    provisioner.provisionPersonalWorkspace(account, intent);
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
}
