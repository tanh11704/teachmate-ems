package com.ems.teachmate.marketplace.application.port.out;

import java.util.UUID;

public interface LicenseVerifier {
  boolean hasActiveLicense(UUID accountId, UUID workspaceId, UUID packId, int packVersion);
}
