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
import com.ems.teachmate.identity.application.port.out.RefreshTokenStore;
import com.ems.teachmate.identity.application.port.out.TokenIssuer;
import com.ems.teachmate.identity.application.port.out.TokenIssuer.IssuedToken;
import com.ems.teachmate.identity.application.port.out.WorkspaceStore;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AccountView.MembershipView;
import com.ems.teachmate.identity.application.query.AuthSession;
import com.ems.teachmate.identity.application.query.AuthorizationRedirect;
import com.ems.teachmate.identity.application.query.IssuedAuthSession;
import com.ems.teachmate.identity.domain.exception.DuplicateAccountException;
import com.ems.teachmate.identity.domain.exception.InvalidAuthorizationCodeException;
import com.ems.teachmate.identity.domain.exception.InvalidCredentialsException;
import com.ems.teachmate.identity.domain.exception.InvalidExternalIdentityException;
import com.ems.teachmate.identity.domain.exception.InvalidPasswordException;
import com.ems.teachmate.identity.domain.exception.InvalidRefreshTokenException;
import com.ems.teachmate.identity.domain.exception.PortalAccessDeniedException;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.identity.domain.model.AuthorizationCode;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.MembershipStatus;
import com.ems.teachmate.identity.domain.model.OnboardingIntent;
import com.ems.teachmate.identity.domain.model.RefreshToken;
import com.ems.teachmate.identity.domain.model.WorkspaceProfile;
import com.ems.teachmate.identity.domain.model.WorkspaceType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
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
  private final RefreshTokenStore refreshTokens;
  private final TokenIssuer tokens;
  private final ExternalIdentityVerifier externalIdentities;
  private final PortalRedirectPolicy portalRedirects;
  private final String dummyHash;
  private final Duration refreshTokenTtl;

  public AuthService(
      AccountStore accounts,
      AuthorizationCodeStore authorizationCodes,
      MembershipStore memberships,
      WorkspaceStore workspaces,
      PasswordHasher passwords,
      RbacStore rbac,
      RefreshTokenStore refreshTokens,
      TokenIssuer tokens,
      ExternalIdentityVerifier externalIdentities,
      PortalRedirectPolicy portalRedirects,
      @Value("${teachmate.auth.refresh-token-ttl:P30D}") Duration refreshTokenTtl) {
    this.accounts = accounts;
    this.authorizationCodes = authorizationCodes;
    this.memberships = memberships;
    this.workspaces = workspaces;
    this.passwords = passwords;
    this.rbac = rbac;
    this.refreshTokens = refreshTokens;
    this.tokens = tokens;
    this.externalIdentities = externalIdentities;
    this.portalRedirects = portalRedirects;
    this.refreshTokenTtl = refreshTokenTtl;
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
      Instant now = Clock.systemUTC().instant();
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
        .map(this::accountView)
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
                Clock.systemUTC().instant()));
    return accountView(updated);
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
                Clock.systemUTC().instant()));
    return accountView(updated);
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
    byte[] bytes = new byte[32];
    new SecureRandom().nextBytes(bytes);
    String rawCode = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    Instant now = Clock.systemUTC().instant();
    authorizationCodes.create(
        new AuthorizationCode(
            UUID.randomUUID(),
            hashCode(rawCode),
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
            .consume(hashCode(command.code()), command.redirectUri(), Clock.systemUTC().instant())
            .orElseThrow(InvalidAuthorizationCodeException::new);
    Account account =
        accounts
            .findById(code.accountId())
            .map(AuthService::requireActive)
            .orElseThrow(InvalidAuthorizationCodeException::new);
    return session(account);
  }

  @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
  @Override
  public IssuedAuthSession refresh(String rawToken) {
    if (rawToken == null || rawToken.isBlank()) throw new InvalidRefreshTokenException();
    Instant now = Clock.systemUTC().instant();
    RefreshToken current =
        refreshTokens
            .findByHashForUpdate(hashCode(rawToken))
            .orElseThrow(InvalidRefreshTokenException::new);
    if (current.isExpired(now) || current.isInactive()) {
      refreshTokens.revokeFamily(current.familyId(), now);
      throw new InvalidRefreshTokenException();
    }
    Account account =
        accounts
            .findById(current.accountId())
            .map(AuthService::requireActive)
            .orElseThrow(InvalidRefreshTokenException::new);
    RawRefreshToken replacement = createRefreshToken(account.id(), current.familyId(), now);
    refreshTokens.save(replacement.token());
    refreshTokens.markRotated(current.id(), now, replacement.token().id());
    return buildIssuedSession(account, replacement);
  }

  @Transactional
  @Override
  public void logout(String rawToken) {
    if (rawToken == null || rawToken.isBlank()) return;
    refreshTokens
        .findByHashForUpdate(hashCode(rawToken))
        .ifPresent(
            token -> refreshTokens.revokeFamily(token.familyId(), Clock.systemUTC().instant()));
  }

  private IssuedAuthSession provision(
      String email, String passwordHash, String googleSubject, OnboardingIntent intent) {
    Instant now = Clock.systemUTC().instant();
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
    Instant now = Clock.systemUTC().instant();
    RawRefreshToken refreshToken = createRefreshToken(account.id(), UUID.randomUUID(), now);
    refreshTokens.save(refreshToken.token());
    return buildIssuedSession(account, refreshToken);
  }

  private IssuedAuthSession buildIssuedSession(Account account, RawRefreshToken refreshToken) {
    List<Membership> activeMemberships = memberships.findActiveByAccountId(account.id());
    Map<UUID, Set<String>> effectivePermissions = rbac.findEffectiveByAccountId(account.id());
    IssuedToken token = tokens.issue(account, activeMemberships, effectivePermissions);
    return new IssuedAuthSession(
        new AuthSession(
            token.value(),
            token.expiresAt(),
            accountView(account, activeMemberships, effectivePermissions)),
        refreshToken.raw(),
        refreshToken.token().expiresAt());
  }

  private RawRefreshToken createRefreshToken(UUID accountId, UUID familyId, Instant now) {
    byte[] bytes = new byte[32];
    new SecureRandom().nextBytes(bytes);
    String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    return new RawRefreshToken(
        raw,
        new RefreshToken(
            UUID.randomUUID(),
            familyId,
            accountId,
            hashCode(raw),
            now.plus(refreshTokenTtl),
            null,
            null,
            null,
            now));
  }

  private record RawRefreshToken(String raw, RefreshToken token) {}

  private static Account requireActive(Account account) {
    if (account.status() != AccountStatus.ACTIVE) throw new InvalidCredentialsException();
    return account;
  }

  private AccountView accountView(Account account) {
    return accountView(account, memberships.findActiveByAccountId(account.id()));
  }

  private AccountView accountView(Account account, List<Membership> activeMemberships) {
    return accountView(account, activeMemberships, rbac.findEffectiveByAccountId(account.id()));
  }

  private AccountView accountView(
      Account account,
      List<Membership> activeMemberships,
      java.util.Map<UUID, java.util.Set<String>> effectivePermissions) {
    Map<UUID, WorkspaceProfile> workspaceById =
        workspaces.findByIds(activeMemberships.stream().map(Membership::workspaceId).toList());
    List<MembershipView> views =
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
                        entry.getKey(),
                        workspaceById.get(entry.getKey()).name(),
                        workspaceById.get(entry.getKey()).type(),
                        entry.getValue(),
                        entry.getValue().stream()
                            .map(rbac::findPortalByRole)
                            .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new)),
                        effectivePermissions.getOrDefault(entry.getKey(), java.util.Set.of())))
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

  private static String hashCode(String value) {
    try {
      return java.util.HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 không khả dụng", exception);
    }
  }
}
