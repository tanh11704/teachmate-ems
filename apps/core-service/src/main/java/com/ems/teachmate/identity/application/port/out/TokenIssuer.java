package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.Account;
import java.time.Instant;

public interface TokenIssuer {
  IssuedToken issue(Account account);

  record IssuedToken(String value, Instant expiresAt) {}
}
