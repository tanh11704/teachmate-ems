package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.AccountMailKind;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AccountMailDispatchStore {
  void record(UUID accountId, AccountMailKind kind, Instant at);

  long countSince(UUID accountId, AccountMailKind kind, Instant since);

  Optional<Instant> latest(UUID accountId, AccountMailKind kind);
}
