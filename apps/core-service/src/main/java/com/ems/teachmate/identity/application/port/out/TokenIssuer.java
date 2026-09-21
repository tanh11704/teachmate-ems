package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Membership;
import java.time.Instant;
import java.util.List;

public interface TokenIssuer {
  IssuedToken issue(Account account, List<Membership> memberships);

  record IssuedToken(String value, Instant expiresAt) {}
}
