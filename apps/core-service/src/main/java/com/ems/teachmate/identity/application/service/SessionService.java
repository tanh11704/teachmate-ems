package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.in.SessionUseCase;
import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.RefreshTokenStore;
import com.ems.teachmate.identity.application.query.IssuedAuthSession;
import com.ems.teachmate.identity.domain.exception.InvalidRefreshTokenException;
import com.ems.teachmate.identity.domain.exception.RefreshTokenConcurrencyException;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.identity.domain.model.RefreshToken;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionService implements SessionUseCase {
  private final RefreshTokenStore refreshTokens;
  private final AccountStore accounts;
  private final SessionIssuer sessions;
  private final Clock clock;
  private final Duration reuseGrace;

  SessionService(
      RefreshTokenStore refreshTokens,
      AccountStore accounts,
      SessionIssuer sessions,
      Clock clock,
      @Value("${teachmate.auth.refresh-reuse-grace:PT10S}") Duration reuseGrace) {
    this.refreshTokens = refreshTokens;
    this.accounts = accounts;
    this.sessions = sessions;
    this.clock = clock;
    this.reuseGrace = reuseGrace;
  }

  @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
  @Override
  public IssuedAuthSession refresh(String rawToken) {
    if (rawToken == null || rawToken.isBlank()) throw new InvalidRefreshTokenException();
    Instant now = clock.instant();
    String hash = OpaqueTokens.hash(rawToken);
    // Lock order account -> token, same as admin account locks: the replacement token insert takes
    // a key-share lock on the account row, so locking the token first could deadlock with them.
    UUID accountId =
        refreshTokens.findAccountIdByHash(hash).orElseThrow(InvalidRefreshTokenException::new);
    accounts.lockForSessionRotation(accountId);
    RefreshToken current =
        refreshTokens.findByHashForUpdate(hash).orElseThrow(InvalidRefreshTokenException::new);
    // Nhiều tab/portal dùng chung cookie có thể refresh cùng lúc: request đến sau trong khoảng
    // grace chỉ bị từ chối tạm thời, không bị coi là đánh cắp token và không thu hồi cả family.
    if (!current.isRevoked() && current.wasRotatedWithin(reuseGrace, now))
      throw new RefreshTokenConcurrencyException();
    if (current.isRevoked() || current.isRotated() || current.isExpired(now))
      throw revokeFamily(current, now);
    Optional<Account> account =
        accounts.findById(current.accountId()).filter(SessionService::isActive);
    if (account.isEmpty()) throw revokeFamily(current, now);
    return sessions.rotate(account.get(), current, now);
  }

  @Transactional
  @Override
  public void logout(String rawToken) {
    if (rawToken == null || rawToken.isBlank()) return;
    refreshTokens
        .findByHashForUpdate(OpaqueTokens.hash(rawToken))
        .ifPresent(token -> refreshTokens.revokeFamily(token.familyId(), clock.instant()));
  }

  @Transactional(readOnly = true)
  @Override
  public boolean isSessionActive(UUID accountId, UUID sessionId) {
    return refreshTokens.isSessionActive(sessionId, accountId);
  }

  private InvalidRefreshTokenException revokeFamily(RefreshToken token, Instant now) {
    refreshTokens.revokeFamily(token.familyId(), now);
    return new InvalidRefreshTokenException();
  }

  private static boolean isActive(Account account) {
    return account.status() == AccountStatus.ACTIVE;
  }
}
