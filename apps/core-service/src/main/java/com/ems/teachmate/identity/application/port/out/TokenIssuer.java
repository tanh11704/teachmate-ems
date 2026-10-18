package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.Membership;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface TokenIssuer {
  IssuedToken issue(
      Account account,
      UUID sessionId,
      List<Membership> memberships,
      Map<UUID, Set<String>> permissionsByWorkspace);

  record IssuedToken(String value, Instant expiresAt) {}
}
