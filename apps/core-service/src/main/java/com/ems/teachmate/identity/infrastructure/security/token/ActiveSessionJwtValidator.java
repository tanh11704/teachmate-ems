package com.ems.teachmate.identity.infrastructure.security.token;

import com.ems.teachmate.identity.application.port.in.SessionUseCase;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Từ chối access token của phiên đã logout/bị thu hồi hoặc tài khoản không còn ACTIVE, thay vì để
 * JWT tiếp tục hợp lệ đến khi hết hạn.
 */
@Component
@RequiredArgsConstructor
public class ActiveSessionJwtValidator implements OAuth2TokenValidator<Jwt> {
  private static final OAuth2Error INACTIVE_SESSION =
      new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "Phiên đăng nhập đã kết thúc.", null);

  private final SessionUseCase sessions;

  @Override
  public OAuth2TokenValidatorResult validate(Jwt jwt) {
    UUID accountId = parse(jwt.getSubject());
    UUID sessionId = parse(jwt.getClaimAsString(JwtTokenIssuer.SESSION_CLAIM));
    if (accountId == null || sessionId == null || !sessions.isSessionActive(accountId, sessionId))
      return OAuth2TokenValidatorResult.failure(INACTIVE_SESSION);
    return OAuth2TokenValidatorResult.success();
  }

  private static UUID parse(String value) {
    if (value == null) return null;
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException exception) {
      return null;
    }
  }
}
