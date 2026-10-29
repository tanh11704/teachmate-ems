package com.ems.teachmate.guardian.application.port.out;

import com.ems.teachmate.guardian.application.query.*;
import java.util.*;

public interface GuardianRequestStore {
  record Receipt(
      String requestHash, IssuedGuardianInvitationView issued, LinkedChildView accepted) {}

  Optional<Receipt> lockAndFind(UUID actor, UUID workspace, String operation, String key);

  void save(UUID actor, UUID workspace, String operation, String key, Receipt receipt);
}
