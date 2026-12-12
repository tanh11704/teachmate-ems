package com.ems.teachmate.marketplace.infrastructure.security;

import com.ems.teachmate.marketplace.application.port.out.LicenseVerifier;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Fail closed until marketplace purchase supplies the authoritative license verifier. */
@Component
class DenyUnverifiedLicenses implements LicenseVerifier {
  @Override
  public boolean hasActiveLicense(UUID accountId, UUID workspaceId, UUID packId, int packVersion) {
    return false;
  }
}
