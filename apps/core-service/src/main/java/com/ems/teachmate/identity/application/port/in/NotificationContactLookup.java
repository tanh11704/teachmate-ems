package com.ems.teachmate.identity.application.port.in;

import java.util.Optional;
import java.util.UUID;

public interface NotificationContactLookup {
  /**
   * Active account with a verified mailbox only. Never expose this address to the browser/event.
   */
  Optional<String> verifiedEmail(UUID accountId);

  /** Verified mailbox for a LOCK notice, including a suspended account. */
  Optional<String> verifiedModerationEmail(UUID accountId);
}
