package com.ems.teachmate.identity.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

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
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class SessionServiceTests {
  private static final Instant NOW = Instant.parse("2026-10-17T08:00:00Z");
  private static final String RAW = "test-refresh-token";

  private final RefreshTokenStore refreshTokens = mock(RefreshTokenStore.class);
  private final AccountStore accounts = mock(AccountStore.class);
  private final SessionIssuer issuer = mock(SessionIssuer.class);
  private final SessionService service =
      new SessionService(
          refreshTokens,
          accounts,
          issuer,
          Clock.fixed(NOW, ZoneOffset.UTC),
          Duration.ofSeconds(10));
  private final UUID accountId = UUID.randomUUID();
  private final UUID familyId = UUID.randomUUID();

  @Test
  void activeTokenIsRotated() {
    RefreshToken current = stored(null, null);
    Account account = account(AccountStatus.ACTIVE);
    IssuedAuthSession issued = new IssuedAuthSession(null, "next", NOW.plusSeconds(60));
    when(accounts.findById(accountId)).thenReturn(Optional.of(account));
    when(issuer.rotate(account, current, NOW)).thenReturn(issued);

    assertThat(service.refresh(RAW)).isSameAs(issued);
    InOrder order = inOrder(accounts, refreshTokens);
    order.verify(refreshTokens).findAccountIdByHash(OpaqueTokens.hash(RAW));
    order.verify(accounts).lockForSessionRotation(accountId);
    order.verify(refreshTokens).findByHashForUpdate(OpaqueTokens.hash(RAW));
    verify(refreshTokens, never()).revokeFamily(any(), any());
  }

  @Test
  void replayInsideGraceWindowIsAConflictWithoutRevokingTheFamily() {
    stored(NOW.minusSeconds(10), null);

    assertThatThrownBy(() -> service.refresh(RAW))
        .isInstanceOf(RefreshTokenConcurrencyException.class);
    verify(refreshTokens, never()).revokeFamily(any(), any());
    verifyNoInteractions(issuer);
  }

  @Test
  void replayAfterGraceWindowRevokesTheFamily() {
    stored(NOW.minusSeconds(11), null);

    assertThatThrownBy(() -> service.refresh(RAW)).isInstanceOf(InvalidRefreshTokenException.class);
    verify(refreshTokens).revokeFamily(familyId, NOW);
    verifyNoInteractions(issuer);
  }

  @Test
  void revokedTokenIsRejectedEvenInsideGraceWindow() {
    stored(NOW.minusSeconds(1), NOW.minusSeconds(1));

    assertThatThrownBy(() -> service.refresh(RAW)).isInstanceOf(InvalidRefreshTokenException.class);
    verifyNoInteractions(issuer);
  }

  @Test
  void lockedAccountRevokesTheFamily() {
    for (AccountStatus status :
        new AccountStatus[] {AccountStatus.SUSPENDED, AccountStatus.DISABLED}) {
      reset(refreshTokens, accounts);
      stored(null, null);
      when(accounts.findById(accountId)).thenReturn(Optional.of(account(status)));

      assertThatThrownBy(() -> service.refresh(RAW))
          .isInstanceOf(InvalidRefreshTokenException.class);
      verify(refreshTokens).revokeFamily(familyId, NOW);
    }
    verifyNoInteractions(issuer);
  }

  private RefreshToken stored(Instant usedAt, Instant revokedAt) {
    RefreshToken token =
        new RefreshToken(
            UUID.randomUUID(),
            familyId,
            accountId,
            OpaqueTokens.hash(RAW),
            NOW.plusSeconds(3600),
            usedAt,
            revokedAt,
            usedAt == null ? null : UUID.randomUUID(),
            NOW.minusSeconds(60));
    when(refreshTokens.findAccountIdByHash(OpaqueTokens.hash(RAW)))
        .thenReturn(Optional.of(accountId));
    when(refreshTokens.findByHashForUpdate(OpaqueTokens.hash(RAW))).thenReturn(Optional.of(token));
    return token;
  }

  private Account account(AccountStatus status) {
    return new Account(
        accountId, "session@example.test", null, null, null, null, status, null, NOW, NOW);
  }
}
