package com.ems.teachmate.identity.application.port.in;

import com.ems.teachmate.identity.application.query.IssuedAuthSession;
import java.util.UUID;

public interface SessionUseCase {
  IssuedAuthSession refresh(String refreshToken);

  void logout(String refreshToken);

  /** Phiên còn hiệu lực khi family chưa bị thu hồi và tài khoản vẫn ACTIVE. */
  boolean isSessionActive(UUID accountId, UUID sessionId);
}
