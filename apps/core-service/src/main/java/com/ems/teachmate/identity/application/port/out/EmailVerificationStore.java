package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.EmailVerification;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface EmailVerificationStore {
  void create(EmailVerification verification);

  Optional<EmailVerification> findByTokenHash(String hash);

  Optional<EmailVerification> findByTokenHashForUpdate(String hash);

  Optional<EmailVerification> findLatestByAccountId(UUID accountId);

  void consumeAllForAccount(UUID accountId, Instant now);
}
