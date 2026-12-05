package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.command.ConfirmEmailCommand;
import com.ems.teachmate.identity.application.command.RegisterAccountCommand;
import com.ems.teachmate.identity.application.port.out.AccountMailDispatchStore;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.EmailVerificationStore;
import com.ems.teachmate.identity.application.port.out.PasswordHasher;
import com.ems.teachmate.identity.application.port.out.RefreshTokenStore;
import com.ems.teachmate.identity.application.query.IssuedAuthSession;
import com.ems.teachmate.identity.application.service.AccountMailRequests.RegistrationNoticeRequested;
import com.ems.teachmate.identity.application.service.AccountMailRequests.VerificationMailRequested;
import com.ems.teachmate.identity.domain.exception.InvalidEmailVerificationException;
import com.ems.teachmate.identity.domain.exception.InvalidPasswordException;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountMailKind;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.identity.domain.model.EmailVerification;
import com.ems.teachmate.identity.domain.model.OnboardingIntent;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailVerificationService {
  private final AccountStore accounts;
  private final EmailVerificationStore verifications;
  private final AccountMailDispatchStore dispatches;
  private final PasswordHasher passwords;
  private final RefreshTokenStore refreshTokens;
  private final AccountProvisioner provisioner;
  private final SessionIssuer sessions;
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final Duration ttl;
  private final Duration cooldown;
  private final int maxPerDay;
  private final String dummyHash;

  public EmailVerificationService(
      AccountStore accounts,
      EmailVerificationStore verifications,
      AccountMailDispatchStore dispatches,
      PasswordHasher passwords,
      RefreshTokenStore refreshTokens,
      AccountProvisioner provisioner,
      SessionIssuer sessions,
      ApplicationEventPublisher events,
      Clock clock,
      @Value("${teachmate.auth.email-verification.ttl:PT24H}") Duration ttl,
      @Value("${teachmate.auth.email-verification.resend-cooldown:PT60S}") Duration cooldown,
      @Value("${teachmate.auth.email-verification.max-per-day:5}") int maxPerDay) {
    this.accounts = accounts;
    this.verifications = verifications;
    this.dispatches = dispatches;
    this.passwords = passwords;
    this.refreshTokens = refreshTokens;
    this.provisioner = provisioner;
    this.sessions = sessions;
    this.events = events;
    this.clock = clock;
    this.ttl = ttl;
    this.cooldown = cooldown;
    this.maxPerDay = maxPerDay;
    if (ttl.isNegative() || ttl.isZero() || cooldown.isNegative() || maxPerDay < 1)
      throw new IllegalArgumentException("Cấu hình xác minh email không hợp lệ.");
    this.dummyHash = passwords.hash(UUID.randomUUID().toString());
  }

  @Transactional
  public void register(RegisterAccountCommand command) {
    String email = normalize(command.email());
    int bytes = command.password().getBytes(StandardCharsets.UTF_8).length;
    if (command.password().length() < 12 || bytes > 72) throw new InvalidPasswordException();
    String hash = passwords.hash(command.password());
    // The transaction-scoped lock also covers absent rows: unique-email races never poison the
    // transaction.
    accounts.lockEmail(email);
    Instant now = clock.instant();
    Account account =
        accounts
            .findByEmail(email)
            .orElseGet(
                () ->
                    accounts.create(
                        new Account(
                            UUID.randomUUID(),
                            email,
                            null,
                            null,
                            null,
                            null,
                            AccountStatus.PENDING_VERIFICATION,
                            null,
                            now,
                            now)));
    if (account.status() == AccountStatus.PENDING_VERIFICATION)
      issueVerification(account, hash, command.intent());
    else if (account.status() == AccountStatus.ACTIVE
        && allowed(account.id(), AccountMailKind.REGISTRATION_NOTICE, now)) {
      dispatches.record(account.id(), AccountMailKind.REGISTRATION_NOTICE, now);
      events.publishEvent(new RegistrationNoticeRequested(email));
    }
  }

  @Transactional
  public void resendVerification(String suppliedEmail) {
    String email = normalize(suppliedEmail);
    accounts.lockEmail(email);
    accounts
        .findByEmail(email)
        .ifPresent(
            account -> {
              if (account.status() == AccountStatus.PENDING_VERIFICATION)
                verifications
                    .findLatestByAccountId(account.id())
                    .ifPresent(v -> issueVerification(account, v.passwordHash(), v.intent()));
              else if (legacy(account)) issueVerification(account, account.passwordHash(), null);
            });
  }

  @Transactional
  public IssuedAuthSession confirmEmail(ConfirmEmailCommand command) {
    String hash = OpaqueTokens.hash(command.token());
    Optional<EmailVerification> found = verifications.findByTokenHash(hash);
    if (found.isEmpty()) {
      passwords.matches(command.password(), dummyHash);
      throw new InvalidEmailVerificationException();
    }
    // Always lock email before the token, as Google/registration do, to avoid double provisioning
    // and deadlocks.
    Account initial =
        accounts
            .findById(found.get().accountId())
            .orElseThrow(InvalidEmailVerificationException::new);
    accounts.lockEmail(initial.email());
    EmailVerification v =
        verifications
            .findByTokenHashForUpdate(hash)
            .orElseThrow(InvalidEmailVerificationException::new);
    Instant now = clock.instant();
    Account current =
        accounts
            .findByIdForUpdate(v.accountId())
            .orElseThrow(InvalidEmailVerificationException::new);
    boolean pending = current.status() == AccountStatus.PENDING_VERIFICATION;
    boolean validPassword = passwords.matches(command.password(), v.passwordHash());
    if (!v.isUsable(now)
        || !validPassword
        || (!pending && !legacy(current))
        || (pending && v.intent() == null)
        || (!pending && (v.intent() != null || !v.passwordHash().equals(current.passwordHash()))))
      throw new InvalidEmailVerificationException();
    Account activated =
        accounts.save(
            new Account(
                current.id(),
                current.email(),
                current.displayName(),
                v.passwordHash(),
                current.googleSubject(),
                current.avatarMediaId(),
                AccountStatus.ACTIVE,
                now,
                current.createdAt(),
                now));
    verifications.consumeAllForAccount(current.id(), now);
    refreshTokens.revokeAllForAccount(current.id(), now);
    if (pending) provisioner.provisionPersonalWorkspace(activated, v.intent());
    return sessions.start(activated);
  }

  private static boolean legacy(Account a) {
    return a.status() == AccountStatus.ACTIVE
        && a.emailVerifiedAt() == null
        && a.passwordHash() != null;
  }

  private void issueVerification(Account account, String hash, OnboardingIntent intent) {
    Instant now = clock.instant();
    if (!allowed(account.id(), AccountMailKind.EMAIL_VERIFICATION, now)) return;
    String raw = OpaqueTokens.generate();
    Instant expires = now.plus(ttl);
    verifications.create(
        new EmailVerification(
            UUID.randomUUID(),
            account.id(),
            OpaqueTokens.hash(raw),
            hash,
            intent,
            expires,
            null,
            now));
    dispatches.record(account.id(), AccountMailKind.EMAIL_VERIFICATION, now);
    events.publishEvent(new VerificationMailRequested(account.email(), raw, expires));
  }

  private boolean allowed(UUID id, AccountMailKind kind, Instant now) {
    return dispatches.latest(id, kind).map(at -> !at.plus(cooldown).isAfter(now)).orElse(true)
        && dispatches.countSince(id, kind, now.minus(Duration.ofHours(24))) < maxPerDay;
  }

  private static String normalize(String email) {
    return email.strip().toLowerCase(Locale.ROOT);
  }
}
