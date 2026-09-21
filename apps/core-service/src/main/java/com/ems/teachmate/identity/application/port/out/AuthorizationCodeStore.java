package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.AuthorizationCode;
import java.time.Instant;
import java.util.Optional;

public interface AuthorizationCodeStore {
  void create(AuthorizationCode code);

  Optional<AuthorizationCode> consume(String codeHash, String redirectUri, Instant now);
}
