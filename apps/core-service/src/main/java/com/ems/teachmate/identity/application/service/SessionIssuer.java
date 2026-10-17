package com.ems.teachmate.identity.application.service;

import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.application.port.out.RefreshTokenStore;
import com.ems.teachmate.identity.application.port.out.TokenIssuer;
import com.ems.teachmate.identity.application.port.out.TokenIssuer.IssuedToken;
import com.ems.teachmate.identity.application.query.AuthSession;
import com.ems.teachmate.identity.application.query.IssuedAuthSession;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Membership;
import com.ems.teachmate.identity.domain.model.RefreshToken;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Cấp access token và refresh token cho một phiên (family) mới hoặc đã xoay vòng. */
@Component
class SessionIssuer {
  private final RefreshTokenStore refreshTokens;
  private final MembershipStore memberships;
  private final RbacStore rbac;
  private final TokenIssuer tokens;
  private final AccountViewAssembler accountViews;
  private final Clock clock;
  private final Duration refreshTokenTtl;

  SessionIssuer(
      RefreshTokenStore refreshTokens,
      MembershipStore memberships,
      RbacStore rbac,
      TokenIssuer tokens,
      AccountViewAssembler accountViews,
      Clock clock,
      @Value("${teachmate.auth.refresh-token-ttl:P30D}") Duration refreshTokenTtl) {
    this.refreshTokens = refreshTokens;
    this.memberships = memberships;
    this.rbac = rbac;
    this.tokens = tokens;
    this.accountViews = accountViews;
    this.clock = clock;
    this.refreshTokenTtl = refreshTokenTtl;
  }

  IssuedAuthSession start(Account account) {
    RawRefreshToken refreshToken =
        createRefreshToken(account.id(), UUID.randomUUID(), clock.instant());
    refreshTokens.save(refreshToken.token());
    return issue(account, refreshToken);
  }

  IssuedAuthSession rotate(Account account, RefreshToken current, Instant now) {
    RawRefreshToken replacement = createRefreshToken(account.id(), current.familyId(), now);
    refreshTokens.save(replacement.token());
    refreshTokens.markRotated(current.id(), now, replacement.token().id());
    return issue(account, replacement);
  }

  private IssuedAuthSession issue(Account account, RawRefreshToken refreshToken) {
    List<Membership> activeMemberships = memberships.findActiveByAccountId(account.id());
    Map<UUID, Set<String>> effectivePermissions = rbac.findEffectiveByAccountId(account.id());
    IssuedToken token =
        tokens.issue(
            account, refreshToken.token().familyId(), activeMemberships, effectivePermissions);
    return new IssuedAuthSession(
        new AuthSession(
            token.value(),
            token.expiresAt(),
            accountViews.assemble(account, activeMemberships, effectivePermissions)),
        refreshToken.raw(),
        refreshToken.token().expiresAt());
  }

  private RawRefreshToken createRefreshToken(UUID accountId, UUID familyId, Instant now) {
    String raw = OpaqueTokens.generate();
    return new RawRefreshToken(
        raw,
        new RefreshToken(
            UUID.randomUUID(),
            familyId,
            accountId,
            OpaqueTokens.hash(raw),
            now.plus(refreshTokenTtl),
            null,
            null,
            null,
            now));
  }

  private record RawRefreshToken(String raw, RefreshToken token) {}
}
